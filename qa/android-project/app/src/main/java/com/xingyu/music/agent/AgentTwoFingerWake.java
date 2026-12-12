package com.xingyu.music.agent;

import android.view.MotionEvent;

/**
 * One-shot recognition only. Before a match the child still owns its gesture:
 * no panel, preview, IME change or cancellation. The Activity consumes the rest
 * of the touch stream after a match, independent of the animation lifecycle.
 */
public final class AgentTwoFingerWake {
    private static final float THRESHOLD = 52f;
    private int first = -1, second = -1;
    private long firstAt;
    private float ax, ay, bx, by, span;

    public void reset() {
        first = second = -1;
    }

    private boolean reject() {
        reset();
        return false;
    }

    private static float separation(float x, float y) {
        return (float) Math.hypot(x, y);
    }

    public boolean observe(MotionEvent e, float density, boolean allowed) {
        if (!allowed) return reject();
        float d = Math.max(.1f, density);
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            reset();
            first = e.getPointerId(0);
            firstAt = e.getEventTime();
            ax = e.getX(0) / d;
            ay = e.getY(0) / d;
            return false;
        }
        if (first < 0) return false;
        if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_UP
                || e.getPointerCount() > 2) return reject();
        int a = e.findPointerIndex(first);
        if (a < 0) return reject();
        float x = e.getX(a) / d, y = e.getY(a) / d;
        if (action == MotionEvent.ACTION_POINTER_DOWN) {
            if (second >= 0 || e.getPointerCount() != 2 || e.getEventTime() - firstAt > 350L
                    || separation(x - ax, y - ay) > 16f) return reject();
            int b = e.getActionIndex();
            if (b == a) return reject();
            second = e.getPointerId(b);
            ax = x; ay = y;
            bx = e.getX(b) / d;
            by = e.getY(b) / d;
            span = separation(ax - bx, ay - by);
            if (span < 24f) return reject();
            return false;
        }
        if (action != MotionEvent.ACTION_MOVE && action != MotionEvent.ACTION_POINTER_UP)
            return false;
        if (second < 0) {
            // A list scroll cannot become a wake by adding another finger later.
            if (separation(x - ax, y - ay) > 16f) return reject();
            return false;
        }
        int b = e.findPointerIndex(second);
        if (b < 0 || e.getPointerCount() != 2) return reject();
        float u = e.getX(b) / d, v = e.getY(b) / d;
        float dxA = x - ax, dyA = y - ay, dxB = u - bx, dyB = v - by;
        float dy = Math.min(dyA, dyB);
        float drift = Math.max(Math.abs(dxA), Math.abs(dxB));
        float spanDrift = Math.abs(separation(x - u, y - v) - span);
        if (spanDrift > Math.min(22f, Math.max(8f, span * .18f))
                || Math.abs(dxA - dxB) > 22f || Math.abs(dyA - dyB) > 32f
                || dy < -10f || (drift > 14f && drift * 1.25f >= dy)) return reject();

        // Commit as soon as BOTH fingers qualify. A fast swipe may deliver its
        // first qualifying sample on POINTER_UP. Never wait for it otherwise.
        boolean match = dy >= THRESHOLD && dy > drift * 1.25f;
        if (match || action == MotionEvent.ACTION_POINTER_UP) reset();
        return match;
    }
}
