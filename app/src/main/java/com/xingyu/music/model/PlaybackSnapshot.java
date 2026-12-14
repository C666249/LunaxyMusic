package com.xingyu.music.model;

public final class PlaybackSnapshot {
    public final Song song;
    public final boolean playing;
    public final long positionMs;
    public final long durationMs;
    public final int queueIndex;
    public final int queueSize;
    public final String error;
    public final PlaybackResolverProgress.State resolverProgress;

    public PlaybackSnapshot(Song song, boolean playing, long positionMs, long durationMs, int queueIndex, int queueSize, String error) {
        this(song, playing, positionMs, durationMs, queueIndex, queueSize, error, PlaybackResolverProgress.EMPTY);
    }

    public PlaybackSnapshot(Song song, boolean playing, long positionMs, long durationMs,
                            int queueIndex, int queueSize, String error,
                            PlaybackResolverProgress.State resolverProgress) {
        this.song = song;
        this.playing = playing;
        this.positionMs = Math.max(0L, positionMs);
        this.durationMs = Math.max(0L, durationMs);
        this.queueIndex = queueIndex;
        this.queueSize = queueSize;
        this.error = error;
        this.resolverProgress = resolverProgress;
    }
}
