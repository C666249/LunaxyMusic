package com.xingyu.music.ui;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/** Low-contrast mist field for the Agent transcript; decorative only and allocation-free per frame. */
public final class AgentFogBackdrop extends Drawable {
    private final boolean light;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public AgentFogBackdrop(boolean light) { this.light = light; }

    @Override public void draw(Canvas canvas) {
        Rect b = getBounds();
        float w = Math.max(1f, b.width());
        float h = Math.max(1f, b.height());
        int top = light ? Color.rgb(244, 247, 252) : Color.rgb(7, 9, 15);
        int bottom = light ? Color.rgb(236, 242, 250) : Color.rgb(5, 7, 12);
        paint.setShader(new LinearGradient(0f, 0f, w, h, top, bottom, Shader.TileMode.CLAMP));
        canvas.drawRect(b, paint);

        drawFog(canvas, w * .18f, h * .22f, w * .62f,
                light ? Color.argb(34, 86, 166, 255) : Color.argb(46, 44, 111, 185));
        drawFog(canvas, w * .88f, h * .40f, w * .68f,
                light ? Color.argb(25, 132, 102, 255) : Color.argb(35, 94, 63, 160));
        drawFog(canvas, w * .46f, h * .82f, w * .74f,
                light ? Color.argb(22, 76, 205, 194) : Color.argb(28, 25, 111, 116));
        paint.setShader(null);
    }

    private void drawFog(Canvas canvas, float cx, float cy, float radius, int color) {
        paint.setShader(new RadialGradient(cx, cy, radius,
                new int[]{color, Color.argb(0, Color.red(color), Color.green(color), Color.blue(color))},
                new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, radius, paint);
    }

    @Override public void setAlpha(int alpha) { }
    @Override public void setColorFilter(android.graphics.ColorFilter colorFilter) { }
    @Override public int getOpacity() { return PixelFormat.OPAQUE; }
}
