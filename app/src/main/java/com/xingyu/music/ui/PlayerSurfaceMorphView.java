package com.xingyu.music.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.View;

/**
 * V92.8 Mini -> Full player surface morph.
 *
 * Draws one continuous rounded surface that expands from the mini-player bounds to the full app
 * viewport.  The view lives below the real full-player overlay, so it can provide spatial
 * continuity without scaling/squashing the player's actual controls or changing hit geometry.
 */
public final class PlayerSurfaceMorphView extends View {
    private final RectF start = new RectF();
    private final RectF end = new RectF();
    private final RectF current = new RectF();
    private final Path clip = new Path();
    private final Drawable glass;
    private float progress;
    private boolean holdAtMini;
    private final float startRadiusPx;

    public PlayerSurfaceMorphView(Context context, StarfieldView stars, View radioBackdrop,
                                  LabBackdropFrame page) {
        super(context);
        setClickable(false);
        setFocusable(false);
        startRadiusPx = Ui.dp(context, 23);
        glass = Build.VERSION.SDK_INT >= 33
                ? new LabLiquidGlassDrawable(this, 23f, stars, radioBackdrop, page,
                        LabLiquidGlassDrawable.Surface.MINI_PLAYER)
                : Ui.functionalGlass(23f, context);
    }

    public void setStartRect(float left, float top, float right, float bottom) {
        start.set(left, top, right, bottom);
        invalidate();
    }

    public void setEndRect(float left, float top, float right, float bottom) {
        end.set(left, top, right, bottom);
        invalidate();
    }

    public void setProgress(float value) {
        progress = clamp(value);
        invalidate();
    }

    public void holdGlassThroughLanding() {
        holdAtMini = true;
    }

    /** Crossfade only when every edge is within the local glass handoff distance. */
    public float miniHandoff(float fullProgress) {
        float travel = Math.max(Math.max(Math.abs(end.top - start.top), Math.abs(end.bottom - start.bottom)),
                Math.max(Math.abs(end.left - start.left), Math.abs(end.right - start.right)));
        return 1f - smoothstep(clamp(fullProgress * travel / Ui.dp(getContext(), 24)));
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (start.isEmpty() || end.isEmpty()) return;

        float p = progress;
        current.set(
                lerp(start.left, end.left, p),
                lerp(start.top, end.top, p),
                lerp(start.right, end.right, p),
                lerp(start.bottom, end.bottom, p)
        );
        int opacity = holdAtMini ? 255 : Math.round(255f * (1f - miniHandoff(p)));
        if (opacity == 0) return;
        float radius = startRadiusPx * (1f - p);
        clip.reset();
        clip.addRoundRect(current, radius, radius, Path.Direction.CW);
        int save = opacity == 255 ? canvas.save() : canvas.saveLayerAlpha(current, opacity);
        canvas.clipPath(clip);
        glass.setBounds(Math.round(current.left), Math.round(current.top),
                Math.round(current.right), Math.round(current.bottom));
        glass.draw(canvas);
        canvas.restoreToCount(save);
    }

    private static float lerp(float a, float b, float t) { return a + (b - a) * t; }
    private static float clamp(float v) { return Math.max(0f, Math.min(1f, v)); }
    private static float smoothstep(float v) { return v * v * (3f - 2f * v); }
}
