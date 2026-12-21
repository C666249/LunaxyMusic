package com.xingyu.music.data;

import com.xingyu.music.model.Song;
import com.xingyu.music.model.SourceVariant;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/** Low-concurrency exact identity discovery for imported/library tracks. */
public final class TrackVariantEnricher {
    // Single page per catalog per discovery window. No pagination or blind retries.
    private static final int CATALOG_PAGE_SIZE = 20;
    private static final int MAX_EXACT_IDS = 2;
    private static final double EXACT = 0.98d;
    private static final double STRONG_EXACT = 0.995d;

    private final KuwoMusicApi kuwo = new KuwoMusicApi();
    private final KugouMusicApi kugou = new KugouMusicApi();
    private final NeteaseApi netease = new NeteaseApi();
    private final TrackVariantStore store;
    private final ExecutorService pool = Executors.newFixedThreadPool(2);

    public TrackVariantEnricher(TrackVariantStore store) { this.store = store; }

    /** Search only existing catalog metadata; this does not grant playback access. */
    boolean shouldDiscoverForPlayback(Song anchor) {
        if (anchor == null) return false;
        // Preserve established QQ behavior. For other catalogs only fill a genuine
        // single-platform gap, never widen thin or alternate-edition identities.
        if (!"tx".equals(anchor.source)) {
            if (!("wy".equals(anchor.source) || "kw".equals(anchor.source) || "kg".equals(anchor.source))
                    || !hasReliableMetadata(anchor) || ExactTrackMatcher.alternateRelease(anchor)
                    || anchor.variants().stream().anyMatch(v -> !anchor.source.equals(v.source))) return false;
        }
        return store.shouldEnrich(anchor);
    }

    private static boolean hasReliableMetadata(Song current) {
        String title = current.title.trim();
        return title.codePointCount(0, title.length()) >= 2
                && current.durationMs >= 60_000L && !current.album.trim().isEmpty()
                && !current.artist.trim().isEmpty() && !ExactTrackMatcher.hasAlternateVersionMarker(title);
    }

    public Song enrichIfNeeded(Song song, PlaybackTrace trace) {
        if (song == null) return null;
        Song current = ExactTrackMatcher.sanitizeVariants(store.enrich(song));
        if (Thread.currentThread().isInterrupted() || !store.shouldEnrich(current)) return current;
        String query = query(current);
        List<CatalogJob> jobs = new ArrayList<>();
        // The search page already uses title + artist. Vary retrieval, never identity:
        // for a well-described recording look up the title index, then check raw
        // artist, version and duration locally. Avoid broad one-character queries.
        String title = current.title.trim();
        boolean focused = hasReliableMetadata(current);
        String alternate = focused ? title : query;
        long kwIds = current.variants().stream().filter(v -> "kw".equals(v.source)).count();
        boolean sparse = focused && kwIds == 1 && current.variant("kg") == null
                && current.variant("wy") == null && "tx".equals(current.source);
        if (kwIds == 0 || sparse) jobs.add(new CatalogJob("kw", () -> kuwo.search(alternate, CATALOG_PAGE_SIZE)));
        if (current.variant("kg") == null) jobs.add(new CatalogJob("kg", () -> kugou.search(alternate, CATALOG_PAGE_SIZE)));
        if ("tx".equals(current.source) && current.variant("wy") == null)
            jobs.add(new CatalogJob("wy", () -> netease.search(query, CATALOG_PAGE_SIZE)));
        if (jobs.isEmpty()) return current;
        store.markEnrichAttempt(current);

        try {
            List<Future<List<Song>>> futures = pool.invokeAll(jobs, 7, TimeUnit.SECONDS);
            for (int i = 0; i < futures.size(); i++) {
                Future<List<Song>> f = futures.get(i);
                String platform = jobs.get(i).platform;
                if (f.isCancelled()) {
                    if (trace != null) trace.add("identity-scan", platform + " · 查询未在预算内完成");
                    continue;
                }
                try {
                    List<Song> found = f.get();
                    Song updated = mergeExactIds(current, platform, found);
                    if (trace != null) trace.add("identity-scan", platform + " · 查到="
                            + (found == null ? 0 : found.size()) + " · 新增匹配录音ID="
                            + (updated.variants().size() - current.variants().size()));
                    current = updated;
                } catch (java.util.concurrent.ExecutionException e) {
                    if (trace != null) trace.add("identity-scan", platform + " · 目录查询失败");
                }
            }
        } catch (InterruptedException e) { Thread.currentThread().interrupt(); return current; }
        if (Thread.currentThread().isInterrupted()) return current;
        store.remember(current);
        if (trace != null) trace.add("identity", variantSummary(current));
        return current;
    }

    private static final class CatalogJob implements Callable<List<Song>> {
        final String platform;
        final Callable<List<Song>> request;
        CatalogJob(String platform, Callable<List<Song>> request) { this.platform = platform; this.request = request; }
        @Override public List<Song> call() throws Exception { return request.call(); }
    }

    private static final class Match {
        final Song song;
        final SourceVariant variant;
        final double confidence;
        Match(Song song, SourceVariant variant, double confidence) {
            this.song = song; this.variant = variant; this.confidence = confidence;
        }
    }

    private static Song mergeExactIds(Song anchor, String platform, List<Song> candidates) {
        if (candidates == null || candidates.isEmpty()) return anchor;
        List<Match> qualified = new ArrayList<>();
        for (Song candidate : candidates) {
            double confidence = ExactTrackMatcher.confidence(anchor, candidate);
            if (confidence < EXACT) continue;
            for (SourceVariant v : candidate.variants()) {
                if (!platform.equals(v.source) || v.sourceId.isEmpty()) continue;
                double strict = Math.min(confidence, ExactTrackMatcher.variantConfidence(anchor, v));
                if (strict >= EXACT) qualified.add(new Match(candidate, v, strict));
            }
        }
        // List.sort is stable, leaving original catalog rank as the tie breaker.
        qualified.sort((a, b) -> Double.compare(b.confidence, a.confidence));
        Song result = anchor;
        Set<String> added = new HashSet<>();
        for (SourceVariant existing : anchor.variants())
            if (platform.equals(existing.source)) added.add(existing.sourceId);
        for (Match match : qualified) {
            if (added.size() >= MAX_EXACT_IDS || (!added.isEmpty() && match.confidence < STRONG_EXACT)) break;
            if (!added.add(match.variant.sourceId)) continue;
            Song source = match.song;
            result = result.withVariant(new Song(source.title, source.artist, source.album, source.coverUrl,
                    source.durationMs, java.util.Collections.singletonList(match.variant)));
        }
        return result;
    }

    private static String query(Song s) {
        String artist = s == null ? "" : s.artist;
        if (artist.contains(" / ")) artist = artist.substring(0, artist.indexOf(" / "));
        return (s == null ? "" : s.title) + (artist.trim().isEmpty() ? "" : " " + artist.trim());
    }

    private static String variantSummary(Song s) {
        StringBuilder b = new StringBuilder("exact variants ");
        if (s != null) for (com.xingyu.music.model.SourceVariant v : s.variants()) { if (b.charAt(b.length()-1) != ' ') b.append(','); b.append(v.source); }
        return b.toString();
    }

    public void destroy() { pool.shutdownNow(); }
}
