package com.xingyu.music.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;

/**
 * Compact floating latest-message affordance. While the Agent is running three dots
 * orbit quietly; at completion they converge before a downward arrow is drawn.
 * This view never reads chat contents or talks to AgentRuntime.
 */
public final class AgentLatestJumpView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path arrow = new Path();
    private final Path segment = new Path();
    private float phase;
    private float morph = 1f;
    private boolean running;
    private ValueAnimator orbit;
    private ValueAnimator settle;

    public AgentLatestJumpView(Context context) {
        super(context);
        setClickable(true);
        setFocusable(true);
        setContentDescription("跳转到最新消息");
    }

    public void setRunning(boolean value) {
        if (running == value) return;
        running = value;
        if (settle != null) { settle.cancel(); settle = null; }
        if (running) {
            morph = 0f;
            setContentDescription("Agent 正在工作，点击查看最新进度");
            startOrbit();
        } else {
            stopOrbit();
            setContentDescription("有新的 Agent 回复，点击跳转到最新消息");
            if (SpringMotion.isReducedMotion() || getVisibility() != VISIBLE) {
                morph = 1f;
            } else {
                settle = ValueAnimator.ofFloat(morph, 1f);
                settle.setDuration(480L);
                settle.setInterpolator(new DecelerateInterpolator(1.25f));
                settle.addUpdateListener(a -> { morph = (Float) a.getAnimatedValue(); invalidate(); });
                settle.start();
            }
        }
        invalidate();
    }

    private void startOrbit() {
        if (getVisibility() != VISIBLE || !isAttachedToWindow() || SpringMotion.isReducedMotion()) return;
        if (orbit != null && orbit.isRunning()) return;
        orbit = ValueAnimator.ofFloat(0f, 1f);
        orbit.setDuration(1650L);
        orbit.setRepeatCount(ValueAnimator.INFINITE);
        orbit.setInterpolator(new LinearInterpolator());
        orbit.addUpdateListener(a -> { phase = (Float) a.getAnimatedValue(); invalidate(); });
        orbit.start();
    }

    private void stopOrbit() {
        if (orbit != null) { orbit.cancel(); orbit = null; }
    }

    @Override protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility == VISIBLE && running) startOrbit();
        else if (visibility != VISIBLE) stopOrbit();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (running) startOrbit();
    }

    @Override protected void onDetachedFromWindow() {
        stopOrbit();
        if (settle != null) { settle.cancel(); settle = null; }
        super.onDetachedFromWindow();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float d = getResources().getDisplayMetrics().density;
        float cx = getWidth() * .5f, cy = getHeight() * .5f;
        // Keep a comfortable 48dp tap area, but only draw a compact ~35dp circle.
        float r = Math.max(0f, Math.min(Math.min(getWidth(), getHeight()) * .5f - d * 1.2f, d * 17.2f));
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(225, 9, 15, 26));
        canvas.drawCircle(cx, cy, r, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(d * .85f);
        paint.setColor(Color.argb(85, 192, 217, 236));
        canvas.drawCircle(cx, cy, r, paint);

        float gathered = Math.min(1f, morph / .67f);
        float residualDots = 1f - gathered;
        if (residualDots > 0f) {
            paint.setStyle(Paint.Style.FILL);
            for (int i = 0; i < 3; i++) {
                float angle = (float) (phase * Math.PI * 2 + i * Math.PI * 2 / 3 - Math.PI / 2);
                float dist = (4.5f * d) * (1f - gathered);
                float x = cx + (float)Math.cos(angle) * dist;
                float y = cy + (float)Math.sin(angle) * dist;
                paint.setColor(Color.argb(Math.round(238f * residualDots), 211, 232, 252));
                canvas.drawCircle(x, y, 1.35f * d * (1f - .24f * gathered), paint);
            }
        }
        float arrowReveal = Math.max(0f, Math.min(1f, (morph - .52f) / .48f));
        if (arrowReveal <= 0f) return;
        float top = cy - 5.45f*d, base = cy + 4.65f*d;
        arrow.reset();
        arrow.moveTo(cx, top);
        arrow.lineTo(cx, base);
        arrow.moveTo(cx - 4.3f*d, cy + .3f*d);
        arrow.lineTo(cx, base);
        arrow.lineTo(cx + 4.3f*d, cy + .3f*d);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeWidth(1.45f*d);
        paint.setColor(Color.argb(250, 220, 235, 251));
        PathMeasure measure = new PathMeasure(arrow, false);
        float first = measure.getLength();
        float second = 0f;
        if (measure.nextContour()) second = measure.getLength();
        float visible = arrowReveal * (first + second);
        measure.setPath(arrow, false);
        segment.reset();
        measure.getSegment(0f, Math.min(first, visible), segment, true);
        if (visible > first && measure.nextContour()) measure.getSegment(0f, Math.min(second, visible - first), segment, true);
        canvas.drawPath(segment, paint);
    }
}
