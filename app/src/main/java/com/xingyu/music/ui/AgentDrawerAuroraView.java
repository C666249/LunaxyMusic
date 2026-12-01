package com.xingyu.music.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

/** Static, GPU-friendly full-surface misty aurora background for the conversation drawer. */
public final class AgentDrawerAuroraView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF rect = new RectF();
    public AgentDrawerAuroraView(Context context) { super(context); setClickable(false); }

    private void glow(Canvas canvas, float x, float y, float radius, int center, int middle) {
        if (radius <= 0f) return;
        paint.setShader(new RadialGradient(x, y, radius,
                new int[]{center, middle, Color.TRANSPARENT},
                new float[]{0f, .5f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(x, y, radius, paint);
        paint.setShader(null);
    }

    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        float w = getWidth(), h = getHeight();
        if (w <= 0f || h <= 0f) return;

        rect.set(0, 0, w, h);
        paint.setShader(new LinearGradient(0f, 0f, w * .88f, h,
                new int[]{Color.rgb(20, 32, 52), Color.rgb(10, 18, 33), Color.rgb(56, 30, 87)},
                new float[]{0f, .48f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(rect, paint);
        paint.setShader(null);

        // Diffused blue haze spanning the upper and central area.
        glow(c, w * .16f, h * .12f, w * 1.02f,
                Color.argb(58, 92, 150, 222), Color.argb(22, 56, 109, 177));
        glow(c, w * .80f, h * .18f, w * .94f,
                Color.argb(49, 59, 126, 218), Color.argb(18, 42, 82, 160));
        glow(c, w * .36f, h * .55f, w * .93f,
                Color.argb(28, 64, 132, 208), Color.argb(10, 38, 69, 145));

        // Violet mist fills the lower body instead of being only a corner accent.
        glow(c, w * .54f, h * .96f, w * 1.08f,
                Color.argb(78, 123, 74, 214), Color.argb(26, 88, 50, 164));
        glow(c, w * .92f, h * .78f, w * .78f,
                Color.argb(32, 137, 91, 219), Color.argb(14, 87, 46, 166));

        // Very soft white veil to unify everything into a fog instead of isolated spots.
        paint.setColor(Color.argb(10, 255, 255, 255));
        c.drawRect(rect, paint);
    }
}
