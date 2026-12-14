package com.xingyu.music.data;

import com.xingyu.music.model.Song;
import com.xingyu.music.model.SourceVariant;

/** Trusted adapter that hosts one LX custom-source script inside the restricted runtime. */
public final class LxAudioProvider implements AudioProvider {
    private final android.content.Context context;
    private final ResolverProvider spec;
    private volatile LxSourceRuntime runtime;
    private static final long INIT_WAIT_MS = 3_500L;
    private static final long DIRECT_WAIT_MS = 7_000L;
    private static final long AGGREGATE_WAIT_MS = 15_000L;

    public LxAudioProvider(android.content.Context context, ResolverProvider spec) {
        this.context = context.getApplicationContext();
        this.spec = spec;
        // Warm only the top remote candidates. This downloads source scripts in the
        // background, never music URLs, so the first QQ fallback does not wait for
        // several serial script fetches.
        if ("qdy".equals(spec.id) || "juhe".equals(spec.id)) runtime();
    }

    @Override public String id() { return spec.id; }
    @Override public String label() { return spec.label; }
    @Override public String type() { return "lx-script"; }
    @Override public String backendGroup() { return "lx:" + spec.id; }
    @Override public boolean aggregate() { return spec.aggregateFallback; }

    @Override public int basePriority(String platform) {
        // A warm engine can beat a tiny default preference, never an actual READY affinity.
        // Read only the existing object; ranking must not fetch or initialize scripts.
        LxSourceRuntime current = runtime;
        int base = spec.basePriority + (current != null && current.isReady() ? 32 : 0);
        // Tiny platform hints only shape the very first attempt.  Once a track has
        // a Media3 READY affinity, TrackRouteStore outranks these defaults.
        if ("wy".equals(platform) && "qdy".equals(spec.id)) return base + 22;
        if ("tx".equals(platform)) {
            if ("qdy".equals(spec.id)) return base - 16;   // QQ is the route QDY currently struggles with most.
            if ("huibq".equals(spec.id)) return base - 2; // keep legacy route, but no longer make it the gatekeeper.
        }
        return base;
    }

    @Override public boolean supportsPlatform(SourceVariant variant) throws Exception {
        if (variant == null) return false;
        return runtime().supportsPlatform(variant.source);
    }

    @Override public boolean supportsPlatform(SourceVariant variant, long remainingMs) throws Exception {
        if (variant == null) return false;
        return runtime().supportsPlatform(variant.source, Math.min(remainingMs, INIT_WAIT_MS));
    }

    @Override public boolean supports(SourceVariant variant, String quality) throws Exception {
        if (variant == null) return false;
        return runtime().supportsRoute(variant.source, quality);
    }

    @Override public String capabilityHint() {
        LxSourceRuntime current = runtime;
        return current == null ? "脚本尚未加载" : current.capabilitySummary();
    }

    @Override public AudioCandidate resolve(SourceVariant variant, Song song, String quality,
                                            PlaybackTrace trace) throws Exception {
        return resolveWithWait(variant, song, quality, 34_000L);
    }

    @Override public AudioCandidate resolve(SourceVariant variant, Song song, String quality,
                                            PlaybackTrace trace, long remainingMs) throws Exception {
        return resolveWithWait(variant, song, quality, Math.min(remainingMs, aggregate() ? AGGREGATE_WAIT_MS : DIRECT_WAIT_MS));
    }

    private AudioCandidate resolveWithWait(SourceVariant variant, Song song, String quality, long waitMs) throws Exception {
        long start = System.currentTimeMillis();
        LxSourceRuntime.RuntimeResult result = runtime().musicUrl(variant, song, quality, waitMs);
        long latency = Math.max(1L, System.currentTimeMillis() - start);
        return new AudioCandidate(
                result.url,
                result.quality,
                spec.id,
                spec.label,
                type(),
                backendGroup(),
                SourceHealthStore.routeKey(spec.id, variant.source, result.quality),
                variant,
                latency,
                1.0d, // platform-native ID -> direct candidate for this canonical track
                protocol(result.url),
                "",
                0L);
    }

    @Override public synchronized void resetPinnedSource() {
        if (!"huibq".equals(spec.id)) {
            new SourceScriptStore(context).clearPinned(spec.id);
            recycle();
        }
    }

    @Override public synchronized void recycle() {
        LxSourceRuntime old = runtime;
        runtime = null;
        if (old != null) old.destroy();
    }

    @Override public synchronized void destroy() { recycle(); }

    private synchronized LxSourceRuntime runtime() {
        // A completed initialization failure is terminal for that instance. The
        // hub has already recorded its cooldown before asking this route again.
        if (runtime != null && runtime.initError() != null) recycle();
        if (runtime == null) runtime = new LxSourceRuntime(context, spec);
        return runtime;
    }

    private static String protocol(String url) {
        String lower = url == null ? "" : url.toLowerCase(java.util.Locale.ROOT);
        if (lower.contains(".m3u8") || lower.contains("m3u8?")) return "HLS";
        if (lower.contains(".mpd") || lower.contains("mpd?")) return "DASH";
        return "PROGRESSIVE";
    }
}
