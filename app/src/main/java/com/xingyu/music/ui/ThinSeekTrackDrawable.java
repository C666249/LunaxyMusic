package com.xingyu.music.ui;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/**
 * V129: a truly hairline unplayed SeekBar track, not a filled rounded box.
 * SeekBar may assign this drawable a tall touch/track bound (28-38dp). We
 * explicitly paint only the central 2.4dp and never fill those tall bounds.
 * Motion and colour logic of the V128 album-spectrum progress stay unchanged.
 */
public final class ThinSeekTrackDrawable extends Drawable {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF line = new RectF();
    private final float radius;
    private int alpha = 255;

    public ThinSeekTrackDrawable(float density) {
        radius = 1.2f * Math.max(.75f, density);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.rgb(203, 210, 224));
    }

    @Override public void draw(Canvas canvas) {
        Rect b = getBounds();
        if (b.isEmpty()) return;
        float center = b.exactCenterY();
        line.set(b.left, center - radius, b.right, center + radius);
        paint.setAlpha(Math.round(62f * alpha / 255f));
        canvas.drawRoundRect(line, radius, radius, paint);
    }

    @Override public int getIntrinsicHeight() { return Math.round(radius * 2f); }
    @Override public void setAlpha(int value) {
        alpha = Math.max(0, Math.min(255, value));
        invalidateSelf();
    }
    @Override public void setColorFilter(ColorFilter filter) {
        paint.setColorFilter(filter);
        invalidateSelf();
    }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
