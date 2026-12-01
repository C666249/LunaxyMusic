package com.xingyu.music.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RectF;
import android.view.View;
import android.view.animation.LinearInterpolator;

/**
 * FMV-STATUS-001 · Lifecycle Status Morph.
 *
 * One stable circular glyph owns pending -> running -> done / failed / cancelled.  The drawing is
 * intentionally framework-independent and dependency-free so the Motion Vault contract can live in
 * Lunaxy's native Android UI without importing a web/React implementation.
 *
 * New targets always cancel the previous presentation animator and continue from the currently
 * drawn value.  Decorative travel never owns semantic state and Reduced Motion removes continuous
 * rotation while keeping every state distinguishable.
 */
public final class LifecycleStatusView extends View {
    public enum State { PENDING, RUNNING, DONE, FAILED, CANCELLED }

    private static final float INDETERMINATE_ARC = .68f;
    private static final long SPIN_MS = 1100L;
    private static final long GLYPH_DRAW_MS = 240L;
    private static final long GLYPH_DELAY_MS = 120L;

    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path glyphPath = new Path();
    private final Path glyphSegment = new Path();
    private final PathMeasure glyphMeasure = new PathMeasure();
    private final RectF ringBounds = new RectF();

    private int accentColor;
    private int doneColor;
    private int errorColor = Color.rgb(239, 68, 68);
    private int cancelledColor = Color.rgb(154, 164, 178);
    private State state = State.PENDING;
    private boolean indeterminate;
    private float progress;
    private float rotation;
    private float glyphProgress;
    private float terminalFill;
    private String accessibilityLabel = "任务";

    private ValueAnimator spinAnimator;
    private ValueAnimator progressAnimator;
    private ValueAnimator glyphAnimator;
    private ValueAnimator fillAnimator;

    public LifecycleStatusView(Context context, int accentColor) {
        super(context);
        this.accentColor = accentColor;
        this.doneColor = accentColor;
        ringPaint.setStyle(Paint.Style.STROKE);
        ringPaint.setStrokeCap(Paint.Cap.ROUND);
        ringPaint.setStrokeJoin(Paint.Join.ROUND);
        fillPaint.setStyle(Paint.Style.FILL);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        updateAccessibility();
    }

    public void setAccessibilityLabel(String label) {
        accessibilityLabel = label == null || label.trim().isEmpty() ? "任务" : label.trim();
        updateAccessibility();
    }

    public void setAccentColor(int color) {
        accentColor = color;
        invalidate();
    }

    public void setDoneColor(int color) {
        doneColor = color;
        invalidate();
    }

    public void setErrorColor(int color) {
        errorColor = color;
        invalidate();
    }

    public State getState() { return state; }

    public void setPending() {
        cancelTransientAnimators();
        state = State.PENDING;
        indeterminate = false;
        progress = 0f;
        glyphProgress = 0f;
        terminalFill = 0f;
        rotation = 0f;
        updateAccessibility();
        invalidate();
    }

    public void setRunningIndeterminate() {
        cancelTransientAnimators();
        state = State.RUNNING;
        indeterminate = true;
        glyphProgress = 0f;
        terminalFill = 0f;
        updateAccessibility();
        startSpinIfNeeded();
        invalidate();
    }

    public void setRunningProgress(float nextProgress, boolean animate) {
        float target = clamp01(nextProgress);
        stopSpin();
        if (progressAnimator != null) progressAnimator.cancel();
        if (glyphAnimator != null) glyphAnimator.cancel();
        if (fillAnimator != null) fillAnimator.cancel();
        state = State.RUNNING;
        indeterminate = false;
        glyphProgress = 0f;
        terminalFill = 0f;
        final float start = progress;
        if (!animate || SpringMotion.isReducedMotion() || Math.abs(start - target) < .002f) {
            progress = target;
            updateAccessibility();
            invalidate();
            return;
        }
        progressAnimator = ValueAnimator.ofFloat(start, target);
        progressAnimator.setDuration(300L);
        progressAnimator.setInterpolator(SpringMotion.CONTROL_MORPH);
        progressAnimator.addUpdateListener(a -> {
            progress = (Float) a.getAnimatedValue();
            updateAccessibility();
            invalidate();
        });
        progressAnimator.start();
    }

    public void setDone(boolean animate) { setTerminal(State.DONE, animate); }
    public void setFailed(boolean animate) { setTerminal(State.FAILED, animate); }
    public void setCancelled(boolean animate) { setTerminal(State.CANCELLED, animate); }

    private void setTerminal(State target, boolean animate) {
        if (target != State.DONE && target != State.FAILED && target != State.CANCELLED) return;
        cancelTransientAnimators();
        state = target;
        indeterminate = false;
        progress = 1f;
        glyphProgress = 0f;
        terminalFill = 0f;
        updateAccessibility();
        if (!animate || SpringMotion.isReducedMotion()) {
            glyphProgress = 1f;
            terminalFill = 1f;
            invalidate();
            return;
        }
        fillAnimator = ValueAnimator.ofFloat(0f, 1f);
        fillAnimator.setDuration(190L);
        fillAnimator.setInterpolator(SpringMotion.CONTROL_MORPH);
        fillAnimator.addUpdateListener(a -> {
            terminalFill = (Float) a.getAnimatedValue();
            invalidate();
        });
        fillAnimator.start();

        glyphAnimator = ValueAnimator.ofFloat(0f, 1f);
        glyphAnimator.setStartDelay(GLYPH_DELAY_MS);
        glyphAnimator.setDuration(GLYPH_DRAW_MS);
        glyphAnimator.setInterpolator(SpringMotion.CONTROL_MORPH);
        glyphAnimator.addUpdateListener(a -> {
            glyphProgress = (Float) a.getAnimatedValue();
            invalidate();
        });
        glyphAnimator.start();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        startSpinIfNeeded();
    }

    @Override protected void onDetachedFromWindow() {
        cancelTransientAnimators();
        super.onDetachedFromWindow();
    }

    private void startSpinIfNeeded() {
        if (!isAttachedToWindow() || state != State.RUNNING || !indeterminate || SpringMotion.isReducedMotion()) {
            stopSpin();
            rotation = 0f;
            return;
        }
        if (spinAnimator != null && spinAnimator.isRunning()) return;
        spinAnimator = ValueAnimator.ofFloat(rotation, rotation + 360f);
        spinAnimator.setDuration(SPIN_MS);
        spinAnimator.setRepeatCount(ValueAnimator.INFINITE);
        spinAnimator.setInterpolator(new LinearInterpolator());
        spinAnimator.addUpdateListener(a -> {
            rotation = ((Float) a.getAnimatedValue()) % 360f;
            invalidate();
        });
        spinAnimator.start();
    }

    private void stopSpin() {
        if (spinAnimator != null) spinAnimator.cancel();
        spinAnimator = null;
    }

    private void cancelTransientAnimators() {
        stopSpin();
        if (progressAnimator != null) progressAnimator.cancel();
        if (glyphAnimator != null) glyphAnimator.cancel();
        if (fillAnimator != null) fillAnimator.cancel();
        progressAnimator = null;
        glyphAnimator = null;
        fillAnimator = null;
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        float size = Math.min(w, h);
        float cx = w * .5f;
        float cy = h * .5f;
        float radius = size * .285f;
        float stroke = Math.max(1.5f, size * .064f);
        ringBounds.set(cx - radius, cy - radius, cx + radius, cy + radius);

        ringPaint.setStrokeWidth(stroke);
        ringPaint.setPathEffect(null);
        ringPaint.setAlpha(255);

        if (state == State.PENDING) {
            ringPaint.setColor(withAlpha(accentColor, .52f));
            float circumference = (float) (Math.PI * 2f * radius);
            float dash = Math.max(stroke * 1.25f, circumference / 18f);
            ringPaint.setPathEffect(new DashPathEffect(new float[] { dash, dash * .72f }, 0f));
            canvas.drawOval(ringBounds, ringPaint);
            ringPaint.setPathEffect(null);
            return;
        }

        if (state == State.RUNNING) {
            ringPaint.setColor(withAlpha(accentColor, .18f));
            canvas.drawOval(ringBounds, ringPaint);
            ringPaint.setColor(accentColor);
            if (indeterminate) {
                float start = -90f + (SpringMotion.isReducedMotion() ? 0f : rotation);
                canvas.drawArc(ringBounds, start, 360f * INDETERMINATE_ARC, false, ringPaint);
            } else {
                canvas.drawArc(ringBounds, -90f, 360f * clamp01(progress), false, ringPaint);
            }
            return;
        }

        int terminalColor = state == State.DONE ? doneColor
                : state == State.FAILED ? errorColor : cancelledColor;
        if (terminalFill > .001f) {
            fillPaint.setColor(withAlpha(terminalColor, .06f * terminalFill));
            canvas.drawCircle(cx, cy, radius - stroke * .9f, fillPaint);
        }
        ringPaint.setColor(terminalColor);
        canvas.drawOval(ringBounds, ringPaint);

        glyphPath.reset();
        if (state == State.DONE) {
            glyphPath.moveTo(cx - size * .15f, cy + size * .005f);
            glyphPath.lineTo(cx - size * .035f, cy + size * .12f);
            glyphPath.lineTo(cx + size * .17f, cy - size * .13f);
        } else {
            glyphPath.moveTo(cx - size * .115f, cy - size * .115f);
            glyphPath.lineTo(cx + size * .115f, cy + size * .115f);
            glyphPath.moveTo(cx + size * .115f, cy - size * .115f);
            glyphPath.lineTo(cx - size * .115f, cy + size * .115f);
        }
        drawGlyphSegment(canvas, glyphPath, clamp01(glyphProgress), ringPaint);
    }

    private void drawGlyphSegment(Canvas canvas, Path source, float fraction, Paint paint) {
        if (fraction <= 0f) return;
        // Done is one contour; failed/cancelled are two. Draw contours sequentially so a cross
        // traces instead of appearing as two unrelated lines.
        glyphMeasure.setPath(source, false);
        int contour = 0;
        do {
            float length = glyphMeasure.getLength();
            float local = state == State.DONE ? fraction : clamp01(fraction * 2f - contour);
            if (local > 0f && length > 0f) {
                glyphSegment.reset();
                glyphMeasure.getSegment(0f, length * local, glyphSegment, true);
                canvas.drawPath(glyphSegment, paint);
            }
            contour++;
        } while (glyphMeasure.nextContour());
    }

    private void updateAccessibility() {
        String suffix;
        switch (state) {
            case RUNNING:
                suffix = indeterminate ? "正在处理" : "正在处理 " + Math.round(clamp01(progress) * 100f) + "%";
                break;
            case DONE: suffix = "已完成"; break;
            case FAILED: suffix = "失败"; break;
            case CANCELLED: suffix = "已取消"; break;
            default: suffix = "等待中"; break;
        }
        setContentDescription(accessibilityLabel + "，" + suffix);
    }

    private static int withAlpha(int color, float alpha) {
        int a = Math.max(0, Math.min(255, Math.round(Color.alpha(color) * clamp01(alpha))));
        return Color.argb(a, Color.red(color), Color.green(color), Color.blue(color));
    }

    private static float clamp01(float value) { return Math.max(0f, Math.min(1f, value)); }
}
