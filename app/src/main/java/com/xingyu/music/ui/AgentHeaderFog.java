package com.xingyu.music.ui;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.os.Build;
import android.view.View;

/** Renders the scene behind the Agent toolbar, with a fog edge that fades into the transcript. */
final class AgentHeaderFog extends View {
    private final StarfieldView stars;
    private final LabBackdropFrame transcript;
    private final boolean bottom;
    private final Paint tint = new Paint();
    private final Paint mask = new Paint();
    private final int[] origin = new int[2];
    private final int[] location = new int[2];
    private RenderNode fog;

    AgentHeaderFog(StarfieldView stars, LabBackdropFrame transcript, boolean bottom) {
        super(stars.getContext());
        this.stars = stars;
        this.transcript = transcript;
        this.bottom = bottom;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        mask.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
    }

    @Override protected void onSizeChanged(int w, int h, int oldWidth, int oldHeight) {
        if (h <= 0) return;
        float edge = bottom ? h : 0;
        float fade = bottom ? 0 : h;
        mask.setShader(new LinearGradient(0, edge, 0, fade,
                new int[] {Color.WHITE, Color.WHITE, 0x70ffffff, Color.TRANSPARENT},
                new float[] {0f, .52f, .82f, 1f}, Shader.TileMode.CLAMP));
        int tone = AppearanceSystem.isLight() ? 0x00f4f6fc : 0x00090d14;
        tint.setShader(new LinearGradient(0, edge, 0, fade,
                new int[] {tone | 0xe6000000, tone | 0xcf000000, tone | 0x52000000, tone},
                new float[] {0f, .52f, .82f, 1f}, Shader.TileMode.CLAMP));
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
        float radius = Ui.dp(getContext(), 9);
        int pad = (int) (radius * 2);
        if (fog == null) {
            fog = new RenderNode("Agent toolbar backdrop");
            fog.setRenderEffect(RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP));
        }
        fog.setPosition(-pad, -pad, width + pad, height + pad);
        Canvas capture = fog.beginRecording(width + 2 * pad, height + 2 * pad);
        getLocationInWindow(origin);
        try {
            capture.drawColor(Ui.BG);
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
        int layer = canvas.saveLayer(0, 0, width, height, null);
        canvas.drawRenderNode(fog);
        canvas.drawRect(0, 0, width, height, mask);
        canvas.restoreToCount(layer);
        if (isShown() && !SpringMotion.isReducedMotion()) postInvalidateOnAnimation();
    }
}
