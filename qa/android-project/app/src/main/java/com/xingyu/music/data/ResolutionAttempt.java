package com.xingyu.music.data;

/**
 * A single immersive song-resolution attempt. Explicit cancellation is a neutral SKIPPED
 * outcome, never an unsuccessful probe. All persistent learning writes acquire the same
 * monitor as cancel(), so an obsolete worker cannot mutate health after cancellation.
 * Normal playback passes no token and retains its original exhaustive matrix behavior.
 */
public final class ResolutionAttempt {
    private boolean cancelled;

    public synchronized void cancel() { cancelled = true; }

    public synchronized boolean isActive() {
        return !cancelled && !Thread.currentThread().isInterrupted();
    }

    public synchronized void requireActive() throws InterruptedException {
        if (!isActive()) throw new InterruptedException("Immersive resolution skipped by listener");
    }

    public synchronized void recordIfActive(Runnable write) {
        if (isActive()) write.run();
    }
}
