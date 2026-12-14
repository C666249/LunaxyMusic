package com.xingyu.music.data;

import java.util.HashSet;
import java.util.Set;

/**
 * A single service song-resolution attempt. Explicit cancellation is a neutral SKIPPED
 * outcome, never an unsuccessful probe. All persistent learning writes acquire the same
 * monitor as cancel(), so an obsolete worker cannot mutate health after cancellation.
 * The normal resolver remains serial; it is cancelled only if superseded or stopped.
 */
public final class ResolutionAttempt {
    private boolean cancelled;
    private final Set<String> unavailable = new HashSet<>();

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
