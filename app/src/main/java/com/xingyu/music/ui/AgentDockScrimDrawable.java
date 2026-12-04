package com.xingyu.music.ui;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/** Soft occlusion behind floating suggestions/composer so transcript can scroll underneath cleanly. */
final class AgentDockScrimDrawable extends Drawable {
    private final boolean light;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    AgentDockScrimDrawable(boolean light) { this.light = light; }

    @Override public void draw(Canvas canvas) {
        int w = Math.max(1, getBounds().width());
        int h = Math.max(1, getBounds().height());
        int clear = light ? Color.argb(0, 241, 245, 251) : Color.argb(0, 7, 9, 15);
        int mid = light ? Color.argb(180, 241, 245, 251) : Color.argb(180, 7, 9, 15);
        int solid = light ? Color.argb(246, 241, 245, 251) : Color.argb(246, 7, 9, 15);
        paint.setShader(new LinearGradient(0f, 0f, 0f, h,
                new int[]{clear, mid, solid}, new float[]{0f, .56f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0f, 0f, w, h, paint);
        paint.setShader(null);
    }
    @Override public void setAlpha(int alpha) { }
    @Override public void setColorFilter(android.graphics.ColorFilter colorFilter) { }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
