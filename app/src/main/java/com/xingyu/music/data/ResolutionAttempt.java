package com.xingyu.music.data;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * A single service song-resolution attempt. Explicit cancellation is a neutral SKIPPED
 * outcome, never an unsuccessful probe. All persistent learning writes acquire the same
 * monitor as cancel(), so an obsolete worker cannot mutate health after cancellation.
 * The normal resolver remains serial; it is cancelled only if superseded or stopped.
 */
public final class ResolutionAttempt {
    public enum RouteStage { VERIFYING, SWITCHING }
    public interface Observer { void stage(ResolutionAttempt source, RouteStage stage); }

    private final Observer observer;
    private String requestedRoute = "";
    private RouteStage lastStage;
    private boolean cancelled;

    public ResolutionAttempt() { this(null); }
    public ResolutionAttempt(Observer observer) { this.observer = observer; }

    // These are actual requests/probes. IDs never leave the resolver.
    synchronized void routeRequested(String routeIdentity) {
        if (observer == null || !isActive()) return;
        boolean different = !requestedRoute.isEmpty() && !requestedRoute.equals(routeIdentity);
        requestedRoute = routeIdentity;
        if (different) report(RouteStage.SWITCHING);
    }

    synchronized void checkingCandidate() { report(RouteStage.VERIFYING); }

    private void report(RouteStage stage) {
        if (observer == null || lastStage == stage || !isActive()) return;
        lastStage = stage;
        observer.stage(this, stage);
    }

    private final Set<String> unavailable = new HashSet<>();
    private final Set<String> rejected = new LinkedHashSet<>();

    // Record facts from typed responses only. A later generic SDK error or
    // a lower-quality attempt must not hide the cause seen on another tier.
    synchronized void rejectedProbe(int status) {
        if (!isActive()) return;
        switch (status) {
            case 401: rejected.add("需要授权（401）"); break;
            case 403: rejected.add("访问被拒（403）"); break;
            case 404: rejected.add("未找到资源（404）"); break;
            case 410: rejected.add("地址已失效（410）"); break;
            case 429: rejected.add("请求受限（429）"); break;
        }
    }

    public synchronized String failureSummary(String fallback) {
        return rejected.isEmpty() || !isActive() ? fallback
                : "未能播放，部分线路" + String.join("、", rejected);
    }

    // This ID is local to a single play selection. It contains no media URL
    // and never enters persisted route learning or user diagnostics.
    static boolean excluded(Set<String> prior, String route, String id) {
        return prior.contains(route) || prior.contains(route + "#" + id);
    }

    synchronized void missing(String route, String id) {
        if (isActive()) unavailable.add(route + "#" + id);
    }

    public synchronized void carryMissingTo(Set<String> next) {
        if (isActive()) next.addAll(unavailable);
    }

    public synchronized void cancel() { cancelled = true; }

    public synchronized boolean isActive() {
        return !cancelled && !Thread.currentThread().isInterrupted();
    }

    public synchronized void requireActive() throws InterruptedException {
        if (!isActive()) throw new InterruptedException("Song resolution superseded by listener");
    }

    public synchronized void recordIfActive(Runnable write) {
        if (isActive()) write.run();
    }
}
