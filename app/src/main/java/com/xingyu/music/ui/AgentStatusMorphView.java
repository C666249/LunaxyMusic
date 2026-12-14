package com.xingyu.music.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RectF;
import android.view.View;
import android.view.animation.LinearInterpolator;

/**
 * FMV-STATUS-001, native Android implementation.
 * A single persistent view evolves from an indeterminate progress arc to a
 * hand-drawn success check or failure cross; no glyph replacement or emoji.
 * Uses Canvas/PathMeasure rather than translating React SVG/CSS into a WebView.
 */
public final class AgentStatusMorphView extends View {
    private enum State { RUNNING, SUCCESS, FAILURE, NEUTRAL }
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF ring = new RectF();
    private final Path glyph = new Path();
    private final Path visibleGlyph = new Path();
    private final PathMeasure length = new PathMeasure();
    private State state = State.RUNNING;
    private ValueAnimator motion;
    private float spinFraction;
    private float morphFraction;

    public AgentStatusMorphView(Context context) {
        super(context);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        stroke.setStrokeWidth(Ui.dp(context, 1.9f));
        setContentDescription("工具执行中");
        if (SpringMotion.isReducedMotion()) morphFraction = 1f;
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (state == State.RUNNING) startSpinner();
    }

    @Override protected void onDetachedFromWindow() {
        stopMotion();
        super.onDetachedFromWindow();
    }

    /** Reuse the same status object for a new independent compact task. */
    public void restart() {
        stopMotion();
        state = State.RUNNING;
        spinFraction = 0f;
        morphFraction = 0f;
        setContentDescription("工具执行中");
        startSpinner();
        invalidate();
    }

    @Override public void onVisibilityAggregated(boolean isVisible) {
        super.onVisibilityAggregated(isVisible);
        if (!isVisible) {
            stopMotion();
            if (state != State.RUNNING) morphFraction = 1f;
        } else if (state == State.RUNNING && motion == null) {
            startSpinner();
        }
    }

    private void stopMotion() {
        if (motion != null) { motion.cancel(); motion = null; }
    }

    private void startSpinner() {
        stopMotion();
        if (reduced() || !isAttachedToWindow() || !isShown()) return;
        motion = ValueAnimator.ofFloat(0f, 1f);
        motion.setDuration(950L);
        motion.setRepeatCount(ValueAnimator.INFINITE);
        motion.setRepeatMode(ValueAnimator.RESTART);
        motion.setInterpolator(new LinearInterpolator());
        motion.addUpdateListener(animation -> {
            spinFraction = (Float) animation.getAnimatedValue();
            invalidate();
        });
        motion.start();
    }

    /** Completion is one-way: duplicate callbacks cannot replay or regress the check. */
    public void finish(boolean success) {
        finish(success ? AgentToolOutcome.SUCCESS : AgentToolOutcome.FAILED);
    }

    void finish(AgentToolOutcome outcome) {
        if (state != State.RUNNING) return;
        stopMotion();
        state = (outcome == AgentToolOutcome.SUCCESS || outcome == AgentToolOutcome.READ) ? State.SUCCESS :
                outcome == AgentToolOutcome.FAILED ? State.FAILURE : State.NEUTRAL;
        setContentDescription(outcome.label);
        if (reduced() || !isAttachedToWindow() || !isShown()) {
            morphFraction = 1f;
            invalidate();
            return;
        }
        motion = ValueAnimator.ofFloat(0f, 1f);
        motion.setDuration(510L); // 260ms ring morph; ~240ms check/X path drawing
        motion.setInterpolator(new LinearInterpolator());
        motion.addUpdateListener(animation -> {
            morphFraction = (Float) animation.getAnimatedValue();
            invalidate();
        });
        motion.start();
    }

    private boolean reduced() {
        return SpringMotion.isReducedMotion() || !ValueAnimator.areAnimatorsEnabled();
    }

    private static float clamp(float value) { return Math.max(0f, Math.min(1f, value)); }
    private static float smooth(float x) { x = clamp(x); return x * x * (3f - 2f * x); }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float centerX = getWidth() * .5f;
        float centerY = getHeight() * .5f;
        float size = Math.min(getWidth(), getHeight());
        if (size <= 0f) return;
        float unit = size / 24f;
        canvas.save();
        canvas.translate(centerX, centerY);
        canvas.scale(unit, unit);
        stroke.setStrokeWidth(2.25f);
        ring.set(-8f, -8f, 8f, 8f);

        if (state == State.RUNNING) {
            stroke.setColor(Color.rgb(138, 204, 248));
            stroke.setAlpha(230);
            // Nexa 149 twelve-spoke spinner, native Canvas; no layout changes per frame.
            int phase=(int)(spinFraction*12f)%12;
            for(int i=0;i<12;i++){canvas.save();canvas.rotate(i*30f);
                stroke.setAlpha(45+Math.floorMod(i-phase,12)*17);
                canvas.drawLine(0,-9.5f,0,-5.5f,stroke);canvas.restore();}
            stroke.setAlpha(255);
        } else {
            float vanish = smooth(morphFraction / .52f);
            stroke.setColor(state == State.SUCCESS ? Color.rgb(111, 225, 165) :
                    state == State.FAILURE ? Color.rgb(255, 160, 161) : Color.rgb(238, 198, 120));
            stroke.setAlpha(Math.round(170f * (1f - vanish)));
            if (vanish < 1f) canvas.drawArc(ring, -90f, 360f - vanish * 120f, false, stroke);

            // Path trim reveals the same glyph geometrically, never a text glyph swap.
            float reveal = smooth((morphFraction - .37f) / .47f);
            if (reveal > 0f) {
                glyph.reset();
                if (state == State.SUCCESS) {
                    glyph.moveTo(-7f, .2f);
                    glyph.lineTo(-1.7f, 5.3f);
                    glyph.lineTo(7.5f, -5.8f);
                } else if (state == State.NEUTRAL) {
                    glyph.moveTo(-5f, 0f);
                    glyph.lineTo(5f, 0f);
                } else {
                    glyph.moveTo(-5.2f, -5.2f); glyph.lineTo(5.2f, 5.2f);
                    glyph.moveTo(5.2f, -5.2f); glyph.lineTo(-5.2f, 5.2f);
                }
                visibleGlyph.reset();
                length.setPath(glyph, false);
                float total = length.getLength();
                if (state != State.FAILURE) {
                    length.getSegment(0f, total * reveal, visibleGlyph, true);
                } else {
                    // Independently reveal both strokes for a balanced failure X.
                    float first = clamp(reveal * 2f);
                    length.getSegment(0f, total * first, visibleGlyph, true);
                    if (length.nextContour()) {
                        float second = clamp(reveal * 2f - 1f);
                        length.getSegment(0f, length.getLength() * second, visibleGlyph, true);
                    }
                }
                stroke.setAlpha(255);
                canvas.drawPath(visibleGlyph, stroke);
            }
        }
        canvas.restore();
    }
}
