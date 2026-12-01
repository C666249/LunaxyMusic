package com.xingyu.music.ui;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;

/**
 * V131 B / Light Sweep 0.7x: cover-reactive continuous spectrum + one left-to-right
 * translucent highlight curtain. Shared by the native full-player SeekBar and the
 * original 2dp mini progress strip; the painter NEVER draws a playhead or a rail.
 * The spectrum clock follows playback; the light beam flows while paused.
 */
public final class LightSweepPainter {
    // Web B preset: background 8.4s/0.7 = 12.0s, highlight 1.45s/0.7 = 2.0714s.
    public static final long PALETTE_PERIOD_MS = 12000L;
    public static final long SWEEP_PERIOD_MS = 2071L;
    private static final float[] STOPS={0f,.15f,.32f,.51f,.69f,.86f,1f};
    private static final float[] BEAM_STOPS={0f,.25f,.40f,.49f,.57f,.77f,1f};
    private final float density;
    private final Paint gradientPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint beamPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix matrix = new Matrix();
    private final RectF fill = new RectF();
    private final Path clipping = new Path();
    private final LinearGradient beamShader;
    private LinearGradient paletteShader;
    private int paletteAccent;
    private boolean paletteLight;

    public LightSweepPainter(float density) {
        this.density=Math.max(.75f,density);
        gradientPaint.setStyle(Paint.Style.FILL);
        glowPaint.setStyle(Paint.Style.FILL);
        beamPaint.setStyle(Paint.Style.FILL);
        beamShader = new LinearGradient(0,0,1,0,
                new int[]{0x00ffffff,0x04ffffff,0x34ffffff,0x94ffffff,
                        0x38ffffff,0x06ffffff,0x00ffffff},
                BEAM_STOPS, Shader.TileMode.CLAMP);
    }

    public void draw(Canvas canvas, float left, float middle, float width, float height,
                     PlaybackHighlightState state, long now, int opacity, boolean softGlow) {
        if(width <= 0f || height <= 0f || opacity <= 0) return;
        final boolean light = Ui.isLightAppearance();
        final int accent = state==null ? Color.rgb(158,188,238) : state.accent(now);
        if(paletteShader==null || accent!=paletteAccent || light!=paletteLight) {
            // First and last colors match in the playlist palette, so REPEAT is seamless.
            // V133: the player progress uses a clean, album-led palette. Do NOT
            // change the playlist halo palette: its intentionally dark stop is
            // unsuitable for a narrow progress line, especially at low progress.
            paletteShader = new LinearGradient(0f,0f,1f,0f,
                    cleanProgressColors(accent), STOPS, Shader.TileMode.REPEAT);
            paletteAccent=accent;
            paletteLight=light;
        }
        final float half=height*.5f;
        final float radius=Math.min(half,width*.5f);
        fill.set(left,middle-half,left+width,middle+half);
        final long elapsed=state==null ? 0L : state.motionElapsedMs(now);
        final float colorPhase=SpringMotion.isReducedMotion()? .12f
                : (elapsed % PALETTE_PERIOD_MS)/(float)PALETTE_PERIOD_MS;
        matrix.reset();
        matrix.setScale(Math.max(1f,width),1f);
        matrix.postTranslate(left-colorPhase*width,0f);
        paletteShader.setLocalMatrix(matrix);
        if (softGlow) {
            glowPaint.setShader(paletteShader);
            glowPaint.setAlpha(Math.round(opacity*.20f));
            canvas.drawRoundRect(left,middle-half-.9f*density,
                    left+width,middle+half+.9f*density,
                    radius+.9f*density,radius+.9f*density,glowPaint);
            glowPaint.setShader(null);
        }
        gradientPaint.setShader(paletteShader);
        gradientPaint.setAlpha(opacity);
        canvas.drawRoundRect(fill,radius,radius,gradientPaint);
        gradientPaint.setShader(null);

        if(state==null || SpringMotion.isReducedMotion()) return;
        // The beam travels continuously across the filled region then loops. No
        // separate bright playhead is added to the mini player.
        final float bandWidth=Math.max(18f*density,width*.46f);
        final float sweepPhase=(now % SWEEP_PERIOD_MS)/(float)SWEEP_PERIOD_MS;
        final float bandX=left-bandWidth+sweepPhase*(width+2f*bandWidth);
        matrix.reset();
        matrix.setScale(bandWidth,1f);
        matrix.postTranslate(bandX,0f);
        beamShader.setLocalMatrix(matrix);
        beamPaint.setShader(beamShader);
        beamPaint.setAlpha(opacity);
        clipping.reset();
        clipping.addRoundRect(fill,radius,radius,Path.Direction.CW);
        int checkpoint=canvas.save();
        canvas.clipPath(clipping);
        canvas.drawRect(bandX,middle-half,bandX+bandWidth,middle+half,beamPaint);
        canvas.restoreToCount(checkpoint);
        beamPaint.setShader(null);
    }
    /**
     * V133 player-only palette: neighboring hues and a bounded value/saturation.
     * The playlist halo deliberately has a dark node; this progress palette does
     * not. All seven stops are fully opaque, so overlapping dark/translucent
     * colors cannot create muddy spots on short progress segments.
     * First == last keeps the existing repeating, scrolling shader seamless.
     */
    private static int[] cleanProgressColors(int accent) {
        float[] hsv = new float[3];
        Color.colorToHSV(accent, hsv);
        hsv[1] = clamp(hsv[1], .20f, .68f);
        hsv[2] = clamp(hsv[2], .72f, 1f);
        int base = Color.HSVToColor(hsv);
        int light = mixWithWhite(base, .18f);
        int warm = analogous(base, -15f, .97f, 1.025f);
        int cool = analogous(base, 17f, .93f, 1.015f);
        // No black stop, harsh saturation spike, or suddenly dark hue bridge.
        // The center is a soft transition of adjacent cover-related tones.
        int bridge = ensureBrightness(blend(warm, cool, .52f));
        int calm = mixWithWhite(base, .09f);
        return new int[]{light, base, warm, bridge, cool, calm, light};
    }

    private static int analogous(int base, float hueShift, float satScale, float valueScale) {
        float[] hsv = new float[3];
        Color.colorToHSV(base, hsv);
        hsv[0] = (hsv[0] + hueShift + 360f) % 360f;
        hsv[1] = clamp(hsv[1] * satScale, .20f, .68f);
        hsv[2] = clamp(hsv[2] * valueScale, .72f, 1f);
        return Color.HSVToColor(hsv);
    }

    private static int ensureBrightness(int color) {
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        if (hsv[2] >= .72f) return color;
        hsv[2] = .72f;
        return Color.HSVToColor(hsv);
    }

    private static int mixWithWhite(int color, float t) {
        return blend(color, Color.WHITE, t);
    }

    private static int blend(int from, int to, float t) {
        float p = clamp(t, 0f, 1f);
        return Color.rgb(
                Math.round(Color.red(from) + (Color.red(to) - Color.red(from)) * p),
                Math.round(Color.green(from) + (Color.green(to) - Color.green(from)) * p),
                Math.round(Color.blue(from) + (Color.blue(to) - Color.blue(from)) * p));
    }

    private static float clamp(float x, float lo, float hi) {
        return Math.max(lo, Math.min(hi, x));
    }

}
