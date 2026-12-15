package com.xingyu.music.data;

import android.content.Context;

import com.xingyu.music.model.Song;
import com.xingyu.music.model.SourceVariant;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * Lunaxy V48 route matrix.
 *
 * Catalog variant and audio provider are independent axes.  The scheduler ranks
 * Provider x Variant cells globally, so a broken TX route does not need to die
 * through every provider before an exact KW/KG variant can win.
 */
public final class AudioProviderHub {
    private static final long AUTH_COOLDOWN = 5L * 60L * 1000L;
    private static final long RATE_COOLDOWN = 20L * 60L * 1000L;
    private static final long BLOCK_COOLDOWN = 60L * 60L * 1000L;
    private static final long SOFT_NETWORK_COOLDOWN = 15L * 1000L;
    private static final long INIT_COOLDOWN = 60L * 1000L;
    private static final long SERVICE_COOLDOWN = 60L * 1000L;
    private static final long RECENT_READY_WINDOW = 10L * 60L * 1000L;
    private static final long MATRIX_BUDGET_MS = 20_000L;
    private static final int MATRIX_MAX_VISITED_CELLS = 18;
    private static final int MATRIX_MAX_RESOLVE_ATTEMPTS = 14;
    private static final String[] MATRIX_PLATFORMS = {"tx", "kw", "kg", "wy"};

    private final LongSupplier nanos;
    private final SourceHealthStore health;
    private final TrackRouteStore trackRoutes;
    private final List<AudioProvider> providers = new ArrayList<>();
    private final ConcurrentHashMap<String, Long> recentReady = new ConcurrentHashMap<>();

    public AudioProviderHub(Context context) {
        this(context, System::nanoTime);
    }

    AudioProviderHub(Context context, LongSupplier nanos) {
        this.nanos = nanos;
        Context app = context.getApplicationContext();
        health = new SourceHealthStore(app);
        trackRoutes = new TrackRouteStore(app);
        add(app, new ResolverProvider("qdy", "全豆要 QDY", jsdelivr("qdy"), "", 108, true));
        add(app, new ResolverProvider("huibq", "Huibq", "", "source/huibq-latest.js", 102, false));
        add(app, new ResolverProvider("juhe", "Juhe 聚合", jsdelivr("juhe"), "", 116, true));
        add(app, new ResolverProvider("flower", "Flower 野花", jsdelivr("flower"), "", 106, false));
        add(app, new ResolverProvider("grass", "Grass", jsdelivr("grass"), "", 100, false));
        add(app, new ResolverProvider("sixyin", "SixYin 六音", jsdelivr("sixyin"), "", 96, false));
        add(app, new ResolverProvider("ikun", "ikun", jsdelivr("ikun"), "", 92, false));
    }

    public AudioCandidate resolveMatrix(Song song,
                                        String quality,
                                        Set<String> excludedRoutes,
                                        Set<String> qualityIndependentProviderPlatforms,
                                        PlaybackTrace trace) throws Exception {
        return resolveMatrix(song, quality, excludedRoutes, qualityIndependentProviderPlatforms, trace, null);
    }

    /** A cancellation-aware route search; null retains the original normal mode. */
    public AudioCandidate resolveMatrix(Song song,
                                        String quality,
                                        Set<String> excludedRoutes,
                                        Set<String> qualityIndependentProviderPlatforms,
                                        PlaybackTrace trace,
                                        ResolutionAttempt attempt) throws Exception {
        requireActive(attempt);
        if (song == null) throw new ResolverFailure(ResolverFailure.Kind.UNKNOWN, "Canonical Track 为空", false);
        List<SourceVariant> variants = song.variants();
        if (variants.isEmpty()) throw new ResolverFailure(ResolverFailure.Kind.TRACK_UNAVAILABLE, "歌曲没有可用平台 ID", false);
        Set<String> excluded = excludedRoutes == null ? Collections.emptySet() : excludedRoutes;
        Set<String> crossQualitySkips = qualityIndependentProviderPlatforms == null
                ? ConcurrentHashMap.newKeySet() : qualityIndependentProviderPlatforms;
        List<RouteCell> cells = rankedCells(song, quality);
        ResolverFailure last = null;
        boolean lowerQualityMayHelp = false;
        int attempted = 0, visited = 0;
        long matrixStartedAt = nanos.getAsLong();
        boolean deferred = false;
        Set<String> deadBackends = new HashSet<>();
        java.util.EnumSet<ResolverFailure.Kind> observedFailures = java.util.EnumSet.noneOf(ResolverFailure.Kind.class);

        trace.add("matrix", "quality=" + quality + " · variants=" + variantLabels(song) + " · cells=" + cells.size());
        // A fresh URL may replace a 404/410, but only on the first supported tier,
        // after other catalogs have had a chance, once, inside the original budget.
        boolean firstTier = "320k".equals(quality) || variants.stream().noneMatch(v -> v.supports("320k"));
        RouteCell revisit = null;
        // Song deduplicates exact (catalog, native ID) keys. Never request a
        // missing URL twice unless another validated ID was actually tried first.
        Map<String, Integer> triedByProvider = new HashMap<>();
        Set<String> denied = new HashSet<>();
        for (int index = 0; index < cells.size(); index++) {
            RouteCell cell = cells.get(index);
            boolean refreshing = cell == revisit;
            requireActive(attempt);
            if (visited >= MATRIX_MAX_VISITED_CELLS || attempted >= MATRIX_MAX_RESOLVE_ATTEMPTS
                    || remainingMs(matrixStartedAt) <= 0L) {
                trace.add("matrix-budget", "本档查询已达预算 · visited=" + visited + " · attempted=" + attempted
                        + " · elapsed=" + (MATRIX_BUDGET_MS - remainingMs(matrixStartedAt)) + "ms");
                deferred = true;
                if (!"128k".equalsIgnoreCase(quality)) lowerQualityMayHelp = true;
                break;
            }
            AudioProvider provider = cell.provider;
            SourceVariant variant = cell.variant;
            String pp = provider.id() + "|" + variant.source;
            String route = SourceHealthStore.routeKey(provider.id(), variant.source, quality);

            if (refreshing && (denied.contains(provider.id())
                    || triedByProvider.getOrDefault(provider.id(), 0) < 2)) continue;
            if (deadBackends.contains(provider.backendGroup())) {
                trace.add("matrix-skip", provider.label() + " · backend " + provider.backendGroup() + " 本轮已熔断");
                continue;
            }
            if (crossQualitySkips.contains(pp)) {
                trace.add("matrix-skip", provider.label() + " × " + Song.providerLabel(variant.source) + " · 上一档已证明与码率无关");
                continue;
            }
            if (ResolutionAttempt.excluded(excluded, route, variant.sourceId)) {
                if (!"128k".equalsIgnoreCase(quality) && variant.supports("128k")) lowerQualityMayHelp = true;
                trace.add("route-skip", provider.label() + " × " + Song.providerLabel(variant.source) + " / " + quality + " · 本轮已失败");
                continue;
            }
            if (!variant.supports(quality)) {
                if (!"128k".equalsIgnoreCase(quality)) lowerQualityMayHelp = true;
                continue;
            }
            if (health.cooling(provider.id(), variant.source, quality)) {
                if (!"128k".equalsIgnoreCase(quality) && variant.supports("128k")
                        && !health.cooling(provider.id(), variant.source, "128k")) lowerQualityMayHelp = true;
                long seconds = Math.max(1L, health.cooldownRemaining(provider.id(), variant.source, quality) / 1000L);
                trace.add("matrix-skip", provider.label() + " × " + Song.providerLabel(variant.source) + " · 冷却 " + seconds + "s");
                continue;
            }

            visited++; // Only cells that can actually interrogate a provider consume the cap.
            boolean requestingUrl = false;
            boolean shortFinalSlot = false;
            long start = System.currentTimeMillis();
            try {
                if (!provider.supportsPlatform(variant, Math.max(0L, remainingMs(matrixStartedAt)))) {
                    trace.add("matrix-skip", provider.label() + " × " + Song.providerLabel(variant.source) + " · 平台不支持");
                    crossQualitySkips.add(pp);
                    continue;
                }
                if (!provider.supports(variant, quality)) {
                    trace.add("matrix-skip", provider.label() + " × " + Song.providerLabel(variant.source) + " · 不支持 " + quality);
                    if (!"128k".equalsIgnoreCase(quality)) lowerQualityMayHelp = true;
                    continue;
                }
                long remaining = remainingMs(matrixStartedAt);
                if (remaining < 500L) {
                    trace.add("matrix-budget", "本档剩余时间不足，不再发起新请求");
                    deferred = true;
                    if (!"128k".equalsIgnoreCase(quality)) lowerQualityMayHelp = true;
                    break;
                }
                requireActive(attempt);
                attempted++;
                requestingUrl = true;
                // A near-deadline attempt shorter than even the direct route slot
                // is not a full chance. Never infer this from an HTTP response.
                shortFinalSlot = remaining < 7_000L;
                triedByProvider.merge(provider.id(), 1, Integer::sum);
                if (refreshing) trace.add("matrix-revisit", provider.label() + " × " + Song.providerLabel(variant.source)
                        + " / " + quality + " · 其他记录未命中，限一次重新取址");
                if (attempt != null) attempt.routeRequested(route + "#" + variant.sourceId);
                trace.add("route", provider.label() + " × " + Song.providerLabel(variant.source) + " → " + quality
                        + " · score=" + cell.score);
                AudioCandidate candidate = provider.resolve(variant, song, quality, trace,
                        refreshing ? Math.min(remaining, 7_000L) : remaining);
                // Slow uninterruptible providers must not record results for skipped songs.
                requireActive(attempt);
                if (candidate == null || !candidate.valid()) throw new ResolverFailure(ResolverFailure.Kind.INVALID_CANDIDATE, provider.label() + " 返回无效音频候选", false);
                if (candidate.matchConfidence < 0.98d) throw new ResolverFailure(ResolverFailure.Kind.INVALID_CANDIDATE, "Exact Track Gate 拒绝低置信候选", false);

                if (provider.aggregate()) {
                    if (refreshing && remainingMs(matrixStartedAt) < 500L) { deferred = true; continue; }
                    if (attempt != null) attempt.checkingCandidate();
                    AudioUrlProbe.Result probe = AudioUrlProbe.check(candidate.url);
                    requireActive(attempt);
                    if (!probe.checked && !probe.playable) {
                        deferred = true;
                        if (attempt != null) attempt.missing(route, variant.sourceId);
                        if (!"128k".equalsIgnoreCase(quality) && variant.supports("128k"))
                            lowerQualityMayHelp = true;
                        trace.add("matrix-defer", provider.label() + " × " + Song.providerLabel(variant.source)
                                + " / " + quality + " · 音频响应超时，继续核验其他候选");
                        continue;
                    }
                    if (probe.checked && !probe.playable) {
                        if (attempt != null) attempt.rejectedProbe(probe.statusCode);
                        ResolverFailure failure = ResolverFailure.http(probe.statusCode, "HTTP " + probe.statusCode + " · " + probe.reason);
                        if (probe.statusCode >= 500 && probe.statusCode <= 599)
                            failure = new ResolverFailure(ResolverFailure.Kind.TRACK_UNAVAILABLE, failure.getMessage(), false);
                        trace.add("candidate-reject", provider.label() + " × " + Song.providerLabel(variant.source) + " / " + failure.getMessage());
                        boolean missing = probe.statusCode == 404 || probe.statusCode == 410;
                        // Keep the local one-time refresh eligible. Only a later
                        // renderer fallback needs this exact ID's miss evidence.
                        boolean candidateOnly = missing || (probe.statusCode >= 200 && probe.statusCode < 300);
                        if (candidateOnly && attempt != null) attempt.missing(route, variant.sourceId);
                        if (probe.statusCode == 401 || probe.statusCode == 403 || probe.statusCode == 429)
                            denied.add(provider.id());
                        final ResolverFailure confirmed = failure;
                        recordIfActive(attempt, () -> {
                            if (candidateOnly) health.candidateMiss(provider.id(), variant.source, quality, confirmed.getMessage());
                            else health.routeFailure(provider.id(), variant.source, quality, confirmed.getMessage(), 0L);
                            if (confirmed.kind == ResolverFailure.Kind.AUTH_OR_FORBIDDEN
                                    || confirmed.kind == ResolverFailure.Kind.RATE_LIMITED)
                                applyFailureScope(provider, variant.source, quality, confirmed);
                        });
                        if (probe.statusCode == 401 || probe.statusCode == 403 || probe.statusCode == 429
                                || probe.statusCode >= 500) crossQualitySkips.add(pp);
                        else if (!"128k".equalsIgnoreCase(quality) && variant.supports("128k")) lowerQualityMayHelp = true;
                        last = failure;
                        observedFailures.add(failure.kind);
                        if (missing && firstTier && revisit == null && !denied.contains(provider.id())) {
                            // Reuse this exact, validated ID. Never rebuild the engine. If a
                            // different ID on the same service works first, this never runs.
                            int after = index, firstPassEnd = index, nextExactId = -1;
                            for (int j = index + 1; j < cells.size(); j++) {
                                RouteCell next = cells.get(j);
                                if (next.provider != provider || !next.variant.supports(quality)) continue;
                                after = j;
                                if (next.pass == 0) firstPassEnd = j;
                                if (nextExactId < 0 && next.variant.source.equals(variant.source)
                                        && !next.variant.sourceId.equals(variant.sourceId)
                                        && !ResolutionAttempt.excluded(excluded, route, next.variant.sourceId))
                                    nextExactId = j;
                            }
                            // A recently verified route returning 410 may have a stale URL.
                            // Still try each different catalog first; otherwise repeated IDs
                            // in one catalog can consume the entire tier. Also preserve the
                            // first unseen exact ID on the proven platform: it should not
                            // lose its first slot to an identical ID's second request.
                            long age = System.currentTimeMillis() - health.lastOkAt(provider.id(), variant.source, quality);
                            if (probe.statusCode == 410 && cell.pass == 0 && firstPassEnd > index
                                    && age >= 0 && age <= RECENT_READY_WINDOW)
                                after = Math.max(firstPassEnd, nextExactId);
                            revisit = cell;
                            cells.add(after + 1, revisit);
                        }
                        continue;
                    }
                    if (refreshing && (!probe.checked || probe.statusCode < 200 || probe.statusCode >= 300
                            || remainingMs(matrixStartedAt) <= 0L)) {
                        deferred = true;
                        trace.add("matrix-defer", provider.label() + " · 重取地址未及时通过核验");
                        continue;
                    }
                    if (probe.checked) trace.add("candidate-probe", provider.label() + " × " + Song.providerLabel(variant.source)
                            + " / HTTP " + probe.statusCode + " · declared=" + declaredType(probe.contentType)
                            + " · 待解码核验");
                }

                long latency = Math.max(1L, System.currentTimeMillis() - start);
                recordIfActive(attempt, () -> health.resolverCandidate(provider.id(), variant.source, quality, latency));
                requireActive(attempt);
                trace.add("audio-candidate", provider.label() + " × " + Song.providerLabel(variant.source)
                        + " / confidence " + Math.round(candidate.matchConfidence * 100d) + "% / "
                        + candidate.protocol + " / " + latency + "ms · 等待 Media3 READY");
                return candidate;
            } catch (Exception e) {
                // Interruptions and expired requests are SKIPPED, not resolver failures.
                requireActive(attempt);
                if (e instanceof java.util.concurrent.TimeoutException) {
                    // A local waiting limit is not evidence of a provider outage. Do not
                    // persist a failure or cooldown. Retain real provider 403/429 handling.
                    deferred = true;
                    // A discretionary refresh has a shorter timeout. It cannot
                    // disqualify unrelated IDs that have not had their first turn.
                    if (!refreshing) deadBackends.add(provider.backendGroup());
                    boolean truncatedWait = shortFinalSlot && remainingMs(matrixStartedAt) <= 0L;
                    if (requestingUrl && !refreshing && !truncatedWait) crossQualitySkips.add(pp);
                    else if (!"128k".equalsIgnoreCase(quality) && variant.supports("128k")) lowerQualityMayHelp = true;
                    trace.add("matrix-defer", provider.label() + (requestingUrl ? " · 取址等待上限 / " : " · 尚在启动 / ")
                            + (System.currentTimeMillis()-start) + "ms");
                    continue;
                }
                ResolverFailure failure = e instanceof ResolverFailure ? (ResolverFailure) e : ResolverFailure.classify(safe(e));
                last = failure; lowerQualityMayHelp |= failure.lowerQualityMayHelp;
                String friendly = friendlyReason(failure.getMessage());
                if ("huibq".equals(provider.id())) {
                    int http = ResolverHttpDiagnostics.huibqHttpCodeSince(start);
                    if (http >= 500 && http <= 599) {
                        failure = ResolverFailure.http(http, "HTTP " + http + " · Huibq 服务暂不可用，短休后再探");
                        last = failure; friendly = failure.getMessage();
                    }
                }
                observedFailures.add(failure.kind);
                if (failure.kind == ResolverFailure.Kind.AUTH_OR_FORBIDDEN || failure.kind == ResolverFailure.Kind.RATE_LIMITED)
                    denied.add(provider.id());
                final ResolverFailure confirmedFailure = failure;
                final String verifiedReason = friendly;
                recordIfActive(attempt, () -> {
                    health.routeFailure(provider.id(), variant.source, quality, verifiedReason, 0L);
                    applyFailureScope(provider, variant.source, quality, confirmedFailure);
                });
                if (failure.kind == ResolverFailure.Kind.PROVIDER_INIT_FAILED
                        || failure.kind == ResolverFailure.Kind.PROVIDER_UNAVAILABLE
                        || failure.kind == ResolverFailure.Kind.RATE_LIMITED) deadBackends.add(provider.backendGroup());
                switch (failure.kind) {
                    case PLATFORM_UNSUPPORTED: case AUTH_OR_FORBIDDEN: case RATE_LIMITED:
                    case PROVIDER_INIT_FAILED: case PROVIDER_UNAVAILABLE: case NETWORK:
                        crossQualitySkips.add(pp);
                        break;
                    default:
                        if (!"128k".equalsIgnoreCase(quality) && variant.supports("128k")) lowerQualityMayHelp = true;
                }
                trace.add("resolver-fail", provider.label() + " × " + Song.providerLabel(variant.source) + " / " + friendly);
            }
        }

        requireActive(attempt);
        trace.add("matrix-summary", "quality=" + quality + " · actually resolved=" + attempted + " · inspected=" + visited + " · deferred=" + deferred + " · reasons=" + observedFailures);
        String message;
        if (deferred && observedFailures.isEmpty())
            message = "本次音源等待时间已用完，稍后可重试";
        else if (observedFailures.contains(ResolverFailure.Kind.PROVIDER_INIT_FAILED))
            message = "部分音源未能初始化，本轮没有取得可播放音频";
        else if (observedFailures.size() == 1 && observedFailures.contains(ResolverFailure.Kind.AUTH_OR_FORBIDDEN))
            message = "音源拒绝播放请求";
        else if (observedFailures.size() == 1 && observedFailures.contains(ResolverFailure.Kind.RATE_LIMITED))
            message = "音源请求受限，稍后重试";
        else if (observedFailures.size() == 1 && observedFailures.contains(ResolverFailure.Kind.NETWORK))
            message = "音源连接失败，本轮没有取得可播放音频";
        else message = attempted == 0 ? "未找到当前可调用的音源（" + quality + "）" : "音源未返回可播放音频（" + quality + "）";
        ResolverFailure.Kind kind = last != null ? last.kind
                : deferred ? ResolverFailure.Kind.UNKNOWN : ResolverFailure.Kind.TRACK_UNAVAILABLE;
        throw new ResolverFailure(kind, message, lowerQualityMayHelp);
    }

    public void markPlaybackSuccess(AudioCandidate candidate, Song song, long totalLatencyMs) {
        if (candidate == null || candidate.variant == null || song == null || candidate.providerId.isEmpty() || "cache".equals(candidate.providerId)) return;
        health.playbackSuccess(candidate.providerId, candidate.variant.source, candidate.quality, Math.max(1L, totalLatencyMs));
        trackRoutes.markReady(song.key(), candidate.variant.source, candidate.quality, candidate.providerId, candidate.providerLabel);
        recentReady.put(candidate.providerId + "|" + candidate.variant.source, System.currentTimeMillis());
    }

    void markContentMiss(AudioCandidate candidate, String reason) {
        if (candidate == null || candidate.variant == null || candidate.providerId.isEmpty()
                || "cache".equals(candidate.providerId)) return;
        health.candidateMiss(candidate.providerId, candidate.variant.source, candidate.quality, reason);
    }

    public void markPlaybackFailure(AudioCandidate candidate, Song song, String reason) {
        markPlaybackFailure(candidate, song, reason, 0L, -1);
    }

    void markPlaybackFailure(AudioCandidate candidate, Song song, String reason, long cooldownMs, int status) {
        if (candidate == null || candidate.variant == null || song == null || candidate.providerId.isEmpty() || "cache".equals(candidate.providerId)) return;
        String lower = reason == null ? "" : reason.toLowerCase(java.util.Locale.ROOT);
        if (status == 404 || status == 410)
            health.candidateMiss(candidate.providerId, candidate.variant.source, candidate.quality, reason);
        else health.routeFailure(candidate.providerId, candidate.variant.source, candidate.quality, reason, 0L);
        trackRoutes.markFreshFailure(song.key(), candidate.variant.source, candidate.quality, candidate.providerId);
        ResolverFailure.Kind kind = status > 0 ? ResolverFailure.http(status, reason).kind : ResolverFailure.classify(lower).kind;
        if (kind == ResolverFailure.Kind.RATE_LIMITED)
            health.globalFailure(candidate.providerId, reason, Math.max(RATE_COOLDOWN, cooldownMs));
        else if (lower.contains("block ip") || lower.contains("ip 被限制") || lower.contains("当前网络被该音源限制"))
            health.globalFailure(candidate.providerId, reason, BLOCK_COOLDOWN);
        else if (kind == ResolverFailure.Kind.AUTH_OR_FORBIDDEN)
            health.platformFailure(candidate.providerId, candidate.variant.source, reason, Math.max(AUTH_COOLDOWN, cooldownMs));
    }

    public String preferredRoute(Song song, String quality) { return song == null ? "" : trackRoutes.preferredRoute(song.key(), quality); }

    // Cache admission is subject to the same provider and health fences as fresh routes.
    // This is a local recency ceiling, not a claim about the server's signed URL lifetime.
    boolean mayUseReadyCache(PlaybackUrlStore.Entry cached, String platform, String quality) {
        if (cached == null || cached.savedAt <= 0L) return false;
        long now = System.currentTimeMillis();
        if (cached.savedAt > now || now - cached.savedAt > RECENT_READY_WINDOW) return false;
        for (AudioProvider provider : providers) {
            if (provider.id().equals(cached.providerId))
                return !health.cooling(cached.providerId, platform, quality);
        }
        // A retired or anonymous provider cannot be checked. Resolve afresh without deleting data.
        return false;
    }

    public void resetCommunityScripts() {
        for (AudioProvider p : providers) try { p.resetPinnedSource(); } catch (Exception ignored) { }
        recentReady.clear();
    }

    /** V66 soft reset: neutralize route learning without touching READY URL cache or safety cooldowns. */
    public void resetRouteLearning() {
        health.resetLearning();
        trackRoutes.resetLearning();
        recentReady.clear();
    }

    public String statusText() {
        StringBuilder b = new StringBuilder();
        b.append("Lunaxy Route Matrix V4\n")
                .append("横轴 Catalog：QQ(tx) / 酷我(kw) / 酷狗(kg) / 网易(wy)；纵轴 Provider。成功只有 Exact Variant + Media3 READY 才加分，真实失败只做近期降权。\n")
                .append("学习对象是‘歌曲 × Catalog × Provider × 音质’；一个平台失败不会污染同 Provider 的其他平台，旧证据会自动衰减。\n\n");
        for (AudioProvider p : providers) {
            int ok = health.totalOk(p.id()), fail = health.totalFail(p.id());
            b.append(ok > 0 ? "● " : "○ ").append(p.label()).append(" · ").append(p.type()).append(" · backend=").append(p.backendGroup()).append('\n');
            for (String platform : MATRIX_PLATFORMS) {
                int po = health.platformOk(p.id(), platform), pf = health.platformFail(p.id(), platform);
                b.append("   ").append(String.format(java.util.Locale.ROOT, "%-5s", Song.providerLabel(platform) + "(" + platform + ")"))
                        .append(" ").append(po > 0 ? "READY " + po : "未验证");
                if (pf > 0) b.append(" · fail ").append(pf);
                float learn = health.platformLearningScore(p.id(), platform);
                if (Math.abs(learn) >= 0.05f) b.append(" · 近期 ").append(learn > 0 ? "+" : "").append(String.format(java.util.Locale.ROOT, "%.1f", learn));
                b.append('\n');
            }
            String caps = p.capabilityHint(); if (caps != null && !caps.isEmpty()) b.append("   声明：").append(caps).append('\n');
            String last = health.lastReason(p.id()); if (last != null && !last.isEmpty()) b.append("   最近：").append(last).append('\n');
            if (ok == 0 && fail == 0) b.append("   尚无实播样本\n");
        }
        b.append("\nLearning V4：路线偏好按近期真实结果学习，约 ").append(SourceHealthStore.learningHalfLifeDays())
                .append(" 天衰减一半，长期没有新证据会逐步回到中性；历史 READY/fail 总数仅作诊断，不再永久支配排序。\n")
                .append("READY URL 仍是临时快速路径；失效后播放会重新求解 Matrix。TrackVariantStore 身份知识不参与遗忘。");
        return b.toString();
    }

    public String compactStatus() {
        int healthyPlatforms = 0, readyRoutes = 0;
        for (String platform : MATRIX_PLATFORMS) {
            int sum = 0; for (AudioProvider p : providers) sum += health.platformOk(p.id(), platform);
            if (sum > 0) healthyPlatforms++; readyRoutes += sum;
        }
        if (readyRoutes == 0) return "矩阵 V4 · 4 个平台等待首次 READY";
        return "矩阵 V4 · " + healthyPlatforms + "/4 平台有 READY · " + readyRoutes + " 次实播";
    }

    public void destroy() { for (AudioProvider p : providers) try { p.destroy(); } catch (Exception ignored) { } providers.clear(); recentReady.clear(); }

    // A server can send a web error page with status 200. Only record a
    // small, safe Content-Type category. It is not a body or decode check.
    static String declaredType(String header) {
        String t = header == null ? "" : header.split(";", 2)[0].trim().toLowerCase(java.util.Locale.ROOT);
        if (t.startsWith("audio/")) return "audio";
        if (t.equals("text/html")) return "html";
        if (t.equals("application/json")) return "json";
        if (t.equals("application/octet-stream")) return "binary";
        return t.isEmpty() ? "unknown" : "other";
    }

    private List<RouteCell> rankedCells(Song song, String quality) {
        long now = System.currentTimeMillis();
        List<RouteCell> out = new ArrayList<>();
        Map<String, Integer> nextPass = new HashMap<>();
        for (SourceVariant variant : song.variants()) {
            if (variant == null || variant.source.isEmpty() || variant.sourceId.isEmpty()) continue;
            int pass = nextPass.getOrDefault(variant.source, 0);
            if (variant.supports(quality)) nextPass.put(variant.source, pass + 1);
            for (AudioProvider provider : providers) {
                int score = provider.basePriority(variant.source);
                // V66 Learning V4: exact-track affinity is still useful, but it decays instead of
                // acting like a 45-day permanent lock. Provider health uses recent decayed evidence
                // rather than lifetime READY/fail totals.
                score += trackRoutes.globalAffinityBonus(song.key(), quality, variant.source, provider.id());
                score += trackRoutes.platformAffinityBonus(song.key(), variant.source, quality, provider.id());
                Long ready = recentReady.get(provider.id() + "|" + variant.source);
                if (ready != null && now - ready >= 0L && now - ready <= RECENT_READY_WINDOW) score += 3_000;
                else {
                    // Process restart loses the in-memory READY preference. Reuse only
                    // recent actual playback for this exact provider/platform/bitrate.
                    // This just ranks candidates; the existing cooldown and decode gates still apply.
                    long persisted = health.lastOkAt(provider.id(), variant.source, quality);
                    long age = now - persisted;
                    if (persisted > 0L && age >= 0L && age <= RECENT_READY_WINDOW)
                        score += 1_200;
                }
                score += Math.round(health.learningScore(provider.id(), variant.source, quality) * 900f);
                long latency = health.latency(provider.id(), variant.source, quality); if (latency > 0) score -= (int) Math.min(700, latency / 20L);
                out.add(new RouteCell(provider, variant, score, pass));
            }
        }
        out.sort(Comparator.comparingInt((RouteCell c) -> c.score).reversed());
        // Retain the provider's original slots and best recording. Within those
        // slots visit one eligible ID per catalog before its second, then third.
        for (AudioProvider provider : providers) {
            List<RouteCell> choices = new ArrayList<>();
            for (RouteCell cell : out)
                if (cell.provider == provider && cell.variant.supports(quality)) choices.add(cell);
            choices.sort(Comparator.comparingInt(c -> c.pass)); // stable: preserve score within pass
            int n = 0;
            for (int i = 0; i < out.size(); i++)
                if (out.get(i).provider == provider && out.get(i).variant.supports(quality))
                    out.set(i, choices.get(n++));
        }
        return out;
    }

    private void applyFailureScope(AudioProvider provider, String platform, String quality, ResolverFailure failure) {
        if (failure == null) return;
        String reason = friendlyReason(failure.getMessage());
        switch (failure.kind) {
            case RATE_LIMITED: health.globalFailure(provider.id(), reason, RATE_COOLDOWN); break;
            case PROVIDER_INIT_FAILED: health.globalFailure(provider.id(), reason, INIT_COOLDOWN); break;
            case PROVIDER_UNAVAILABLE: health.globalFailure(provider.id(), reason, SERVICE_COOLDOWN); break;
            case AUTH_OR_FORBIDDEN: health.platformFailure(provider.id(), platform, reason, AUTH_COOLDOWN); break;
            case PLATFORM_UNSUPPORTED: health.platformFailure(provider.id(), platform, reason, 10L * 60L * 1000L); break;
            case NETWORK: health.routeCooldown(provider.id(), platform, quality, reason, SOFT_NETWORK_COOLDOWN); break;
            default: break;
        }
    }

    private long remainingMs(long startedNanos) {
        return MATRIX_BUDGET_MS - java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(nanos.getAsLong() - startedNanos);
    }

    private static void requireActive(ResolutionAttempt attempt) throws InterruptedException {
        if (attempt != null) attempt.requireActive();
    }

    /** A verified failure is valid only while the request is still the active song. */
    private static void recordIfActive(ResolutionAttempt attempt, Runnable mutation) {
        if (attempt == null) mutation.run();
        else attempt.recordIfActive(mutation);
    }

    private void add(Context app, ResolverProvider spec) { providers.add(new LxAudioProvider(app, spec)); }
    private static String jsdelivr(String folder) { return "https://fastly.jsdelivr.net/gh/pdone/lx-music-source@main/" + folder + "/latest.js"; }
    private static String variantLabels(Song song) { StringBuilder b = new StringBuilder(); for (SourceVariant v : song.variants()) { if (b.length() > 0) b.append('/'); b.append(v.source); } return b.toString(); }
    private static String friendlyReason(String m) {
        String s = m == null ? "" : m.trim(); String first = s.replace('\r','\n').split("\n",2)[0].trim(); String lower = first.toLowerCase(java.util.Locale.ROOT);
        if (lower.contains("block ip") || lower.contains("ip 被限制")) return "当前网络被该 Provider 限制，已进入保护冷却";
        if (ResolverFailure.classify(first).kind == ResolverFailure.Kind.RATE_LIMITED) return "请求频率受限，已进入保护冷却";
        if (first.contains("初始化")) { String compact = "Provider 初始化失败" + suffix(first); return compact.length() > 110 ? compact.substring(0,110) + "…" : compact; }
        if (first.length() > 130) return first.substring(0,130) + "…"; return first.isEmpty() ? "暂时不可用" : first;
    }
    private static String suffix(String s) { int i=s.indexOf('：'); return i>=0 && i+1<s.length() ? "："+s.substring(i+1) : ""; }
    private static String safe(Exception e) { return e == null || e.getMessage() == null ? "unknown" : e.getMessage(); }
    private static final class RouteCell {
        final AudioProvider provider;
        final SourceVariant variant;
        final int score, pass;
        RouteCell(AudioProvider p, SourceVariant v, int s, int pass) { provider=p; variant=v; score=s; this.pass=pass; }
    }
}
