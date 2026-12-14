package com.xingyu.music.data;

/**
 * A single service song-resolution attempt. Explicit cancellation is a neutral SKIPPED
 * outcome, never an unsuccessful probe. All persistent learning writes acquire the same
 * monitor as cancel(), so an obsolete worker cannot mutate health after cancellation.
 * The normal resolver remains serial; it is cancelled only if superseded or stopped.
 */
public final class ResolutionAttempt {
    private boolean cancelled;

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
