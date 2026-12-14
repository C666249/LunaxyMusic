package com.xingyu.music.model;

/** Read-only presentation evidence for one playback selection, independent of route scoring. */
public final class PlaybackResolverProgress {
    public enum Phase { IDLE, FINDING, VERIFYING, SWITCHING, PLAYED, FAILED }

    public record State(long selection, Phase phase, long startedAtMs, long changedAtMs,
                        long nativeStartedAtMs) {
        public boolean running() {
            return phase == Phase.FINDING || phase == Phase.VERIFYING || phase == Phase.SWITCHING;
        }
        public boolean terminal() { return phase == Phase.PLAYED || phase == Phase.FAILED; }
    }

    public static final State EMPTY = new State(0, Phase.IDLE, 0, 0, -1);
    public static final long REVEAL_DELAY_MS = 340;
    public static final long SUCCESS_HOLD_MS = 790;
    public static final long FAILURE_HOLD_MS = 1580;
    private static final long REQUIRED_ADVANCE_MS = 140;
    private static final long CLOCK_SKEW_MS = 90;
    private State state = EMPTY;
    private String mediaId = "";
    private long firstPosition = -1, firstTime = -1;

    public State state() { return state; }

    public void reset(long now) {
        state = new State(state.selection() + 1, Phase.IDLE, now, now, -1);
        mediaId = "";
        invalidatePlayhead();
    }

    public void lookup(long now, boolean fallback) {
        boolean prior = state.running() || state.phase() == Phase.PLAYED;
        state = new State(state.selection(), fallback && prior ? Phase.SWITCHING : Phase.FINDING,
                prior && state.running() ? state.startedAtMs() : now, now, -1);
        mediaId = "";
        invalidatePlayhead();
    }

    public boolean route(long selection, Phase phase, long now) {
        if (selection != state.selection() || !state.running() || !mediaId.isEmpty()
                || (phase != Phase.VERIFYING && phase != Phase.SWITCHING) || phase == state.phase()) return false;
        state = new State(selection, phase, state.startedAtMs(), now, -1);
        return true;
    }

    /** This ID tags a prepared Media3 item; it is not a URL or a catalog ID. */
    public void prepare(long selection, String id, long now) {
        if (selection != state.selection() || !state.running() || id == null || id.isEmpty()) return;
        mediaId = id;
        invalidatePlayhead();
        state = new State(selection, Phase.VERIFYING, state.startedAtMs(), now, -1);
    }

    public void fail(long selection, long now) {
        if (selection != state.selection() || !(state.running() || state.phase() == Phase.PLAYED)) return;
        state = new State(selection, Phase.FAILED, state.startedAtMs(), now, -1);
        mediaId = "";
        invalidatePlayhead();
    }

    /** On a seek, buffering, pause, or position discontinuity, require fresh playback proof. */
    public void invalidatePlayhead() {
        firstPosition = firstTime = -1;
        if (state.running() && state.nativeStartedAtMs() >= 0)
            state = new State(state.selection(), state.phase(), state.startedAtMs(), state.changedAtMs(), -1);
    }

    /** READY, a matching current item and a verified route are necessary, but never sufficient. */
    public boolean sample(long selection, String item, boolean ready, boolean playing, boolean verified,
                          long position, long now) {
        if (selection != state.selection() || state.phase() != Phase.VERIFYING
                || mediaId.isEmpty() || !mediaId.equals(item)) return false;
        if (!ready || !playing || !verified || position < 0) {
            invalidatePlayhead();
            return false;
        }
        if (firstPosition < 0 || now < firstTime || position < firstPosition
                || position - firstPosition > now - firstTime + CLOCK_SKEW_MS) {
            firstPosition = position;
            firstTime = now;
            state = new State(selection, Phase.VERIFYING, state.startedAtMs(), state.changedAtMs(), now);
            return false;
        }
        if (position - firstPosition < REQUIRED_ADVANCE_MS) return false;
        state = new State(selection, Phase.PLAYED, state.startedAtMs(), now, state.nativeStartedAtMs());
        return true;
    }
}
