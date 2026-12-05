package com.xingyu.music.ui;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.os.Build;
import android.view.View;

/** Composites a blurred background and its tint under the Agent controls. */
final class AgentHeaderFog extends View {
    private static final int GRADIENT_STEPS = 20;
    private static final float BACKDROP_SCALE = .5f;
    private final StarfieldView stars;
    private final LabBackdropFrame transcript;
    private final boolean bottom;
    private final AgentEdgeGlassProfile profile;
    private final Paint tint = new Paint();
    private final Paint mask = new Paint();
    private final Paint colorLayer = new Paint();
    private final int[] origin = new int[2];
    private final int[] location = new int[2];
    private RenderNode fog;

    AgentHeaderFog(StarfieldView stars, LabBackdropFrame transcript, boolean bottom) {
        super(stars.getContext());
        this.stars = stars;
        this.transcript = transcript;
        this.bottom = bottom;
        profile = bottom ? AgentEdgeGlassProfile.BOTTOM : AgentEdgeGlassProfile.TOP;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        mask.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        ColorMatrix saturation = new ColorMatrix();
        saturation.setSaturation(profile.saturation());
        colorLayer.setColorFilter(new ColorMatrixColorFilter(saturation));
    }

    int glassHeightPx() {
        return Ui.dp(getContext(), profile.endDp());
    }

    @Override protected void onSizeChanged(int w, int h, int oldWidth, int oldHeight) {
        if (h > 0) updateGradients(h);
    }

    private void updateGradients(int h) {
        float edge = bottom ? h : 0;
        float fade = edge + (bottom ? -glassHeightPx() : glassHeightPx());
        int size = GRADIENT_STEPS + 2;
        float[] stops = new float[size];
        int[] blurColors = new int[size];
        int[] tintColors = new int[size];
        // The approved black tint is for the dark scene. Keep dark text legible in Moonlight.
        int tintRgb = AppearanceSystem.isLight() ? Ui.BG & 0x00ffffff : profile.tintRgb();
        blurColors[0] = withAlpha(Color.WHITE, profile.blurMix());
        tintColors[0] = withAlpha(tintRgb, profile.opacity());
        for (int i = 0; i <= GRADIENT_STEPS; i++) {
            int stop = i + 1;
            float distance = profile.startDp() + (profile.endDp() - profile.startDp()) * (i / (float) GRADIENT_STEPS);
            float coverage = profile.coverageAt(distance);
            stops[stop] = distance / profile.endDp();
            blurColors[stop] = withAlpha(Color.WHITE, coverage * profile.blurMix());
            tintColors[stop] = withAlpha(tintRgb, coverage * profile.opacity());
        }
        mask.setShader(new LinearGradient(0, edge, 0, fade, blurColors, stops, Shader.TileMode.CLAMP));
        tint.setShader(new LinearGradient(0, edge, 0, fade, tintColors, stops, Shader.TileMode.CLAMP));
    }

    private static int withAlpha(int rgb, float alpha) {
        return (rgb & 0x00ffffff) | (Math.round(alpha * 255f) << 24);
    }

    @Override protected void onDraw(Canvas canvas) {
        int width = getWidth(), height = getHeight();
        if (width <= 0 || height <= 0) return;
        if (Build.VERSION.SDK_INT >= 33 && canvas.isHardwareAccelerated() && !Ui.isReducedTransparency()) {
            drawBlur(canvas, width, height);
        }
        canvas.drawRect(0, 0, width, height, tint);
    }

    private void drawBlur(Canvas canvas, int width, int height) {
        float radius = Ui.dp(getContext(), profile.blurDp());
        int pad = (int) (radius * 2);
        if (fog == null) {
            fog = new RenderNode(bottom ? "Agent bottom backdrop" : "Agent top backdrop");
            float sampleRadius = radius * BACKDROP_SCALE;
            fog.setRenderEffect(RenderEffect.createBlurEffect(sampleRadius, sampleRadius, Shader.TileMode.CLAMP));
        }
        int sampleWidth = (int) Math.ceil((width + 2 * pad) * BACKDROP_SCALE);
        int sampleHeight = (int) Math.ceil((height + 2 * pad) * BACKDROP_SCALE);
        fog.setPosition(0, 0, sampleWidth, sampleHeight);
        Canvas capture = fog.beginRecording(sampleWidth, sampleHeight);
        getLocationInWindow(origin);
        try {
            capture.drawColor(Ui.BG);
            capture.scale(BACKDROP_SCALE, BACKDROP_SCALE);
            int save = capture.save();
            stars.getLocationInWindow(location);
            capture.translate(pad + location[0] - origin[0], pad + location[1] - origin[1]);
            stars.drawLabCapturedFrame(capture);
            capture.restoreToCount(save);
            save = capture.save();
            transcript.getLocationInWindow(location);
            capture.translate(pad + location[0] - origin[0], pad + location[1] - origin[1]);
            transcript.drawCaptured(capture);
            capture.restoreToCount(save);
        } finally {
            fog.endRecording();
        }
        int layer = canvas.saveLayer(0, 0, width, height, colorLayer);
        int sample = canvas.save();
        canvas.translate(-pad, -pad);
        canvas.scale(1f / BACKDROP_SCALE, 1f / BACKDROP_SCALE);
        canvas.drawRenderNode(fog);
        canvas.restoreToCount(sample);
        canvas.drawRect(0, 0, width, height, mask);
        canvas.restoreToCount(layer);
        if (isShown() && !SpringMotion.isReducedMotion()) postInvalidateOnAnimation();
    }
}
