package com.xingyu.music.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;
import android.view.animation.LinearInterpolator;

/** Small ambient Agent identity: one continuous object morphs between idle/listening/thinking/tool/error states. */
public final class AgentOrbView extends View {
    public enum Phase { IDLE, LISTENING, THINKING, TOOL, SPEAKING, ERROR }
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path spark = new Path();
    private final ValueAnimator clock;
    private Phase phase = Phase.IDLE;
    private float progress;
    private float inputLevel;

    public AgentOrbView(Context context) {
        super(context);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        setLayerType(LAYER_TYPE_SOFTWARE, null);
        clock = ValueAnimator.ofFloat(0f, 1f);
        clock.setDuration(2200L);
        clock.setRepeatCount(ValueAnimator.INFINITE);
        clock.setInterpolator(new LinearInterpolator());
        clock.addUpdateListener(a -> { progress = (Float)a.getAnimatedValue(); invalidate(); });
        if (!SpringMotion.isReducedMotion()) clock.start();
    }

    public void setPhase(Phase phase) { this.phase = phase == null ? Phase.IDLE : phase; invalidate(); }
    public Phase phase() { return phase; }
    public void setInputLevel(float level) { inputLevel = Math.max(0f, Math.min(1f, level)); invalidate(); }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (!SpringMotion.isReducedMotion() && !clock.isRunning()) clock.start();
    }
    @Override protected void onDetachedFromWindow() {
        clock.cancel();
        super.onDetachedFromWindow();
    }

    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        float s = Math.min(getWidth(), getHeight());
        float cx = getWidth() * .5f, cy = getHeight() * .5f;
        int accent = phase == Phase.ERROR ? Color.rgb(255, 104, 125)
                : phase == Phase.LISTENING ? Ui.CYAN
                : phase == Phase.TOOL ? Ui.PURPLE : Ui.mix(Ui.CYAN, Ui.PURPLE, .42f);
        float breathe = SpringMotion.isReducedMotion() ? 0f : (float)Math.sin(progress * Math.PI * 2f);
        float level = phase == Phase.LISTENING ? inputLevel : .18f + .10f * breathe;

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(25, Color.red(accent), Color.green(accent), Color.blue(accent)));
        paint.setShadowLayer(s * .19f, 0, 0, Color.argb(80, Color.red(accent), Color.green(accent), Color.blue(accent)));
        c.drawCircle(cx, cy, s * (.27f + .035f * level), paint);
        paint.clearShadowLayer();

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1.4f, s * .026f));
        paint.setColor(Color.argb(105, Color.red(accent), Color.green(accent), Color.blue(accent)));
        float ring = s * (.36f + .012f * breathe);
        RectF r = new RectF(cx-ring, cy-ring, cx+ring, cy+ring);
        float start = progress * 360f;
        float sweep = phase == Phase.THINKING || phase == Phase.TOOL ? 122f : 286f;
        c.drawArc(r, start, sweep, false, paint);
        c.drawArc(r, start + 180f, sweep * .42f, false, paint);

        float core = s * (.12f + .012f * level);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(accent);
        paint.setShadowLayer(s * .08f, 0, 0, Color.argb(150, Color.red(accent), Color.green(accent), Color.blue(accent)));
        drawSpark(c, cx, cy, core, progress * 90f, paint);
        paint.clearShadowLayer();
    }

    private void drawSpark(Canvas c, float cx, float cy, float r, float rotation, Paint p) {
        spark.reset();
        for (int i = 0; i < 8; i++) {
            double a = Math.PI * 2d * i / 8d - Math.PI / 2d;
            float rr = (i & 1) == 0 ? r * 1.45f : r * .48f;
            float x = cx + (float)Math.cos(a) * rr;
            float y = cy + (float)Math.sin(a) * rr;
            if (i == 0) spark.moveTo(x, y); else spark.lineTo(x, y);
        }
        spark.close();
        c.save(); c.rotate(rotation, cx, cy); c.drawPath(spark, p); c.restore();
    }
}
