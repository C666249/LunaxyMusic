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
import android.view.ViewGroup;

/** Floating black edge fog. The original scroll padding is a clear endpoint, not a clipping line. */
final class AgentHeaderFog extends View {
    private static final int GRADIENT_STEPS = 64;
    // Extend only the transition, in physical screen pixels; opaque plateau stays fixed.
    private static final int EXTRA_FADE_PX = 40;
    private static final float BACKDROP_SCALE = .5f;
    private final StarfieldView stars;
    private final LabBackdropFrame transcript;
    private final boolean bottom;
    private final AgentEdgeGlassProfile profile;
    private final Paint tint = new Paint();
    private final Paint softMask = new Paint();
    private final Paint strongMask = new Paint();
    private final Paint colorLayer = new Paint();
    private final int[] origin = new int[2];
    private final int[] location = new int[2];
    private RenderNode backdrop;
    private RenderNode fog;
    private RenderNode softFog;

    AgentHeaderFog(StarfieldView stars, LabBackdropFrame transcript, boolean bottom) {
        super(stars.getContext());
        this.stars = stars;
        this.transcript = transcript;
        this.bottom = bottom;
        profile = bottom ? AgentEdgeGlassProfile.BOTTOM : AgentEdgeGlassProfile.TOP;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        softMask.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        strongMask.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        ColorMatrix saturation = new ColorMatrix();
        saturation.setSaturation(profile.saturation());
        colorLayer.setColorFilter(new ColorMatrixColorFilter(saturation));
    }

    int glassHeightPx() {
        return Ui.dp(getContext(), profile.endDp()) + EXTRA_FADE_PX;
    }

    /** Match the previous readable boundary, including system insets and multiline composer. */
    void setClearAtPx(int clearAt) {
        if (clearAt <= 0) return;
        ViewGroup.LayoutParams params = getLayoutParams();
        if (params != null && params.height != clearAt + EXTRA_FADE_PX) {
            params.height = clearAt + EXTRA_FADE_PX;
            setLayoutParams(params);
        }
    }

    @Override protected void onSizeChanged(int w, int h, int oldWidth, int oldHeight) {
        if (h > 0) updateGradients(h);
    }

    private void updateGradients(int h) {
        float edge = bottom ? h : 0;
        float clear = bottom ? 0 : h;
        // Fade begins within the controls rather than at the old transcript clip edge.
        float originalHeight = Math.max(0, h - EXTRA_FADE_PX);
        float originalSpan = Math.min(originalHeight, Ui.dp(getContext(), bottom ? 72 : 64));
        float start = originalHeight - originalSpan;
        float span = originalSpan + EXTRA_FADE_PX;
        int size = GRADIENT_STEPS + 1;
        float[] stops = new float[size];
        int[] softColors = new int[size];
        int[] strongColors = new int[size];
        int[] tintColors = new int[size];
        int tintRgb = AppearanceSystem.isLight() ? Ui.BG & 0x00ffffff : 0x000000;
        for (int i = 0; i < size; i++) {
            float fraction = i / (float) GRADIENT_STEPS;
            float distance = h * fraction;
            float t = Math.max(0f, Math.min(1f, (distance - start) / span));
            // Zero slope at both ends: no discontinuity in tint or either blur weight.
            float coverage = 1f - t * t * (3f - 2f * t);
            stops[i] = fraction;
            softColors[i] = withAlpha(Color.WHITE, coverage);
            strongColors[i] = withAlpha(Color.WHITE, coverage * coverage);
            tintColors[i] = withAlpha(tintRgb, coverage);
        }
        softMask.setShader(new LinearGradient(0, edge, 0, clear, softColors, stops, Shader.TileMode.CLAMP));
        strongMask.setShader(new LinearGradient(0, edge, 0, clear, strongColors, stops, Shader.TileMode.CLAMP));
        tint.setShader(new LinearGradient(0, edge, 0, clear, tintColors, stops, Shader.TileMode.CLAMP));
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
        // Pure black in dark mode; preserve light-theme contrast when Moonlight is selected.
        canvas.drawRect(0, 0, width, height, tint);
    }

    private void drawBlur(Canvas canvas, int width, int height) {
        float radius = Ui.dp(getContext(), profile.blurDp());
        int pad = (int) (radius * 2);
        if (backdrop == null) {
            backdrop = new RenderNode("Agent shared edge sample");
            fog = new RenderNode("Agent strong edge blur");
            softFog = new RenderNode("Agent soft edge blur");
            float sampleRadius = radius * BACKDROP_SCALE;
            fog.setRenderEffect(RenderEffect.createBlurEffect(sampleRadius, sampleRadius, Shader.TileMode.CLAMP));
            float softRadius = Math.max(1f, sampleRadius * .28f);
            softFog.setRenderEffect(RenderEffect.createBlurEffect(softRadius, softRadius, Shader.TileMode.CLAMP));
        }
        int sampleWidth = (int) Math.ceil((width + 2 * pad) * BACKDROP_SCALE);
        int sampleHeight = (int) Math.ceil((height + 2 * pad) * BACKDROP_SCALE);
        backdrop.setPosition(0, 0, sampleWidth, sampleHeight);
        Canvas capture = backdrop.beginRecording(sampleWidth, sampleHeight);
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
            backdrop.endRecording();
        }
        // Both blur radii sample the same real transcript, never the foreground controls.
        recordBlur(softFog, sampleWidth, sampleHeight);
        recordBlur(fog, sampleWidth, sampleHeight);
        drawMaskedBlur(canvas, softFog, softMask, width, height, pad);
        drawMaskedBlur(canvas, fog, strongMask, width, height, pad);
        if (isShown() && !SpringMotion.isReducedMotion()) postInvalidateOnAnimation();
    }

    private void recordBlur(RenderNode node, int width, int height) {
        node.setPosition(0, 0, width, height);
        Canvas recording = node.beginRecording(width, height);
        try {
            recording.drawRenderNode(backdrop);
        } finally {
            node.endRecording();
        }
    }

    private void drawMaskedBlur(Canvas canvas, RenderNode node, Paint mask, int width, int height, int pad) {
        int layer = canvas.saveLayer(0, 0, width, height, colorLayer);
        int sample = canvas.save();
        canvas.translate(-pad, -pad);
        canvas.scale(1f / BACKDROP_SCALE, 1f / BACKDROP_SCALE);
        canvas.drawRenderNode(node);
        canvas.restoreToCount(sample);
        canvas.drawRect(0, 0, width, height, mask);
        canvas.restoreToCount(layer);
    }
}
