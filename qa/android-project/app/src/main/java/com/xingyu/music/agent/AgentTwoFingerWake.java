package com.xingyu.music.agent;

import android.view.MotionEvent;

/**
 * Raw two-pointer pull in dp. PASS never steals a child gesture. CLAIM is sent once,
 * before the child receives CANCEL; only a qualified two-pointer release can open.
 */
public final class AgentTwoFingerWake {
    public enum Step { PASS, CLAIM, TRACK, OPEN, RETRACT }

    private static final float SLOP = 12f, THRESHOLD = 52f;
    private int first = -1, second = -1;
    private long firstAt, lastAt;
    private float ax, ay, bx, by, span, lastY, velocity, distance;
    private boolean tracking;

    public float travelDp() { return distance; }
    public float velocityDpPerMs() { return velocity; }

    public void reset() {
        first = second = -1;
        tracking = false;
        distance = velocity = lastY = 0;
    }

    private Step reject() {
        boolean wasTracking = tracking;
        reset();
        return wasTracking ? Step.RETRACT : Step.PASS;
    }

    private static float separation(float x, float y) {
        return (float) Math.hypot(x, y);
    }

    public Step observe(MotionEvent e, float density, boolean allowed) {
        if (!allowed) return reject();
        float d = Math.max(.1f, density);
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            reset();
            first = e.getPointerId(0);
            firstAt = e.getEventTime();
            ax = e.getX(0) / d;
            ay = e.getY(0) / d;
            return Step.PASS;
        }
        if (first < 0) return Step.PASS;
        int a = e.findPointerIndex(first);
        if (a < 0 || e.getPointerCount() > 2 ||
                action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_UP) {
            return reject();
        }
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
            lastAt = e.getEventTime();
            if (span < 24f) return reject();
            return Step.PASS;
        }
        if (action != MotionEvent.ACTION_MOVE && action != MotionEvent.ACTION_POINTER_UP)
            return Step.PASS;
        if (second < 0) {
            // A single-finger list scroll cannot become a wake by adding a second finger.
            return separation(x - ax, y - ay) > 16f ? reject() : Step.PASS;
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

        float yTravel = (dyA + dyB) * .5f;
        long elapsed = e.getEventTime() - lastAt;
        if (elapsed > 0) {
            velocity = elapsed > 100L ? 0f : .45f * velocity + .55f * (yTravel - lastY) / elapsed;
            lastAt = e.getEventTime();
            lastY = yTravel;
        }
        if (action == MotionEvent.ACTION_POINTER_UP) {
            if (!tracking || dy < THRESHOLD || dy <= drift * 1.25f) return reject();
            first = second = -1;
            tracking = false;
            return Step.OPEN;
        }
        if (!tracking && (dy < SLOP || dy <= drift * 1.25f)) return Step.PASS;
        distance = Math.max(0f, yTravel - SLOP);
        if (tracking) return Step.TRACK;
        tracking = true;
        return Step.CLAIM;
    }
}
