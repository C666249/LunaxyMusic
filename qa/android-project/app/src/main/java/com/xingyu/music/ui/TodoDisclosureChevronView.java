package com.xingyu.music.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/**
 * Native single-object disclosure chevron for FMV-DISCLOSURE-TODO-001.
 * The same geometry rotates 0° <-> 180°; there is no glyph swap/path swap.
 */
public final class TodoDisclosureChevronView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();

    public TodoDisclosureChevronView(Context context) {
        super(context);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeWidth(Ui.dp(context, 1.65f));
        paint.setColor(Ui.TEXT_2);
        // Bare chevron only: no circular/surface chrome around the FMV disclosure object.
        setBackground(null);
        setClickable(false);
        setFocusable(false);
    }

    public void setChevronColor(int color) {
        paint.setColor(color);
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        float cx = w * .5f;
        float cy = h * .5f;
        float span = Math.min(w, h) * .19f;
        float rise = Math.min(w, h) * .115f;
        path.reset();
        path.moveTo(cx - span, cy - rise);
        path.lineTo(cx, cy + rise);
        path.lineTo(cx + span, cy - rise);
        canvas.drawPath(path, paint);
    }
}
