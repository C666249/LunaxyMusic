package com.xingyu.music.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.view.View;

/** Light frost for in-page surfaces, sampling the scene behind the page. */
public final class FrostedGlassDrawable extends GradientDrawable {
    public interface Backdrop {
        void drawLightFrost(Canvas canvas, View owner);
    }

    private final float radius;
    private final Backdrop backdrop;
    private final boolean frosted;
    private final Path clip = new Path();
    private final RectF shape = new RectF();

    FrostedGlassDrawable(Context context, float corner, int color, int border) {
        radius = Ui.dp(context, corner);
        backdrop = context instanceof Backdrop ? (Backdrop) context : null;
        setCornerRadius(radius);
        int opacity = Color.alpha(color);
        frosted = (opacity != 0 || Color.alpha(border) != 0) && !AppearanceSystem.reduceTransparency();
        if (!frosted) {
            setColor(color);
            setStroke(Ui.dp(context, 1), border);
            return;
        }
        boolean light = AppearanceSystem.isLight();
        boolean brightAction = opacity == 255 && Color.luminance(color) > .35f;
        int base = Ui.mix(Ui.SURFACE, color, opacity < 100 ? .14f : .84f);
        int top = Ui.mix(base, Color.WHITE, light ? .28f : .12f);
        int bottom = Ui.mix(base, light ? Ui.SURFACE : Color.BLACK, .08f);
        int alpha = brightAction ? 230 : light ? 206 : 174;
        setOrientation(Orientation.TL_BR);
        setColors(new int[]{Ui.withAlpha(top, alpha), Ui.withAlpha(base, alpha - 12),
                Ui.withAlpha(bottom, alpha + 6)});
        setStroke(Ui.dp(context, 1),
                Ui.withAlpha(Ui.mix(border, Color.WHITE, .44f), Math.max(light ? 62 : 54, Color.alpha(border))));
    }

    @Override protected void onBoundsChange(Rect bounds) {
        super.onBoundsChange(bounds);
        shape.set(bounds);
        clip.reset();
        float[] corners = getCornerRadii();
        if (corners == null) clip.addRoundRect(shape, radius, radius, Path.Direction.CW);
        else clip.addRoundRect(shape, corners, Path.Direction.CW);
    }

    @Override public void draw(Canvas canvas) {
        if (backdrop != null && canvas.isHardwareAccelerated() && getCallback() instanceof View
                && frosted && !AppearanceSystem.reduceTransparency()) {
            int save = canvas.save();
            canvas.clipPath(clip);
            backdrop.drawLightFrost(canvas, (View) getCallback());
            canvas.restoreToCount(save);
        }
        super.draw(canvas);
    }
}
