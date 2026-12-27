package com.xingyu.music.ui;

import android.content.Context;
import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/** Small dependency-free line icon renderer so the UI does not rely on emoji glyphs. */
public final class IconView extends View {
    public enum Type { HOME, SEARCH, PLAYLIST, HEART, PLAY, PAUSE, NEXT, PREV, PLUS, BACK, MUSIC, MORE, CLOSE, DELETE, DRAG, SHUFFLE, REPEAT, REPEAT_ONE, LAYERS, PALETTE, WEATHER, DOWNLOAD, LOCK, UNLOCK, LOCATE, BELL, SCAN, MIC, TUNE, GRID, SPARK, REFRESH, INFO }

    private static final float[][] PLAY_LEFT = {
            {-0.145f,-0.205f},{0.022f,-0.105f},{0.022f,0.105f},{-0.145f,0.205f}
    };
    private static final float[][] PAUSE_LEFT = {
            {-0.160f,-0.190f},{-0.045f,-0.190f},{-0.045f,0.190f},{-0.160f,0.190f}
    };
    private static final float[][] PLAY_RIGHT = {
            {0.014f,-0.110f},{0.205f,0f},{0.014f,0.110f},{0.014f,-0.110f}
    };
    private static final float[][] PAUSE_RIGHT = {
            {0.045f,-0.190f},{0.160f,-0.190f},{0.160f,0.190f},{0.045f,0.190f}
    };

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final float[] playbackMorphX = new float[4];
    private final float[] playbackMorphY = new float[4];
    private Type type;
    private int color;
    private float strokeDp = 1.72f;
    // V92 motion state. 0=Play outline, 1=Pause bars. HEART uses favoriteFill 0..1.
    private float playbackMorph;
    private float playbackTarget;
    private boolean mingCuteHeart;
    private float favoriteFill;
    private float favoriteTarget;
    private boolean expressivePlaybackMorph;
    private ValueAnimator morphAnimator;
    private ValueAnimator favoriteAnimator;

    public IconView(Context context, Type type, int color) {
        super(context);
        this.type = type;
        this.color = color;
        this.playbackMorph = type == Type.PAUSE ? 1f : 0f;
        this.playbackTarget = this.playbackMorph;
        setClickable(false);
    }

    public void setType(Type type) {
        this.type = type;
        if (type == Type.PLAY) playbackMorph = playbackTarget = 0f;
        else if (type == Type.PAUSE) playbackMorph = playbackTarget = 1f;
        invalidate();
    }

    /** Full Player can opt into the slower fluid split/merge treatment without slowing mini rows. */
    public void setExpressivePlaybackMorph(boolean expressive) {
        expressivePlaybackMorph = expressive;
        invalidate();
    }

    /**
     * Continuous Play ↔ Pause morph. New input cancels the old target and continues from the
     * currently drawn geometry, so rapid taps reverse immediately instead of queueing animations.
     */
    public void setPlaybackState(boolean playing, boolean animate) {
        float target = playing ? 1f : 0f;
        if (animate && morphAnimator != null && morphAnimator.isRunning()
                && Math.abs(playbackTarget - target) < .001f) return;
        if (morphAnimator != null) morphAnimator.cancel();
        playbackTarget = target;
        type = playing ? Type.PAUSE : Type.PLAY;
        float distance = Math.abs(playbackMorph - target);
        if (!animate || distance < .01f) {
            playbackMorph = target; invalidate(); return;
        }
        morphAnimator = ValueAnimator.ofFloat(playbackMorph, target);
        morphAnimator.setDuration(expressivePlaybackMorph
                ? SpringMotion.primaryPlaybackMorphDuration(distance)
                : SpringMotion.controlMorphDuration(distance));
        morphAnimator.setInterpolator(expressivePlaybackMorph
                ? SpringMotion.PRIMARY_TRANSPORT_MORPH
                : SpringMotion.CONTROL_MORPH);
        morphAnimator.addUpdateListener(a -> {
            playbackMorph = (Float) a.getAnimatedValue();
            invalidate();
        });
        morphAnimator.start();
    }

    /** Heart outline ↔ fill morph used by player and song rows. */
    public void setFavoriteState(boolean favorite, boolean animate) {
        float target = favorite ? 1f : 0f;
        if (animate && favoriteAnimator != null && favoriteAnimator.isRunning()
                && Math.abs(favoriteTarget - target) < .001f) return;
        if (favoriteAnimator != null) favoriteAnimator.cancel();
        favoriteTarget = target;
        float distance = Math.abs(favoriteFill - target);
        if (!animate || distance < .01f) {
            favoriteFill = target; invalidate(); return;
        }
        final float start = favoriteFill;
        favoriteAnimator = ValueAnimator.ofFloat(0f, 1f);
        long full = SpringMotion.isReducedMotion() ? SpringMotion.selectionDuration() : (favorite ? 430L : 260L);
        favoriteAnimator.setDuration(Math.max(90L, Math.round(full * Math.max(.42f, distance))));
        favoriteAnimator.setInterpolator(input -> input);
        favoriteAnimator.addUpdateListener(a -> {
            float raw = (Float) a.getAnimatedValue();
            float t = raw * raw * (3f - 2f * raw);
            favoriteFill = start + (target - start) * t;
            invalidate();
        });
        favoriteAnimator.start();
    }
    /** Keep the existing heart fill/burst mechanics, using MingCute Regular geometry on the full player. */
    public void setMingCuteHeart(boolean value) { mingCuteHeart = value; invalidate(); }
    public void setIconColor(int color) { this.color = color; invalidate(); }
    public void setStrokeDp(float strokeDp) { this.strokeDp = strokeDp; invalidate(); }

    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        float w = getWidth(), h = getHeight();
        float s = Math.min(w, h);
        float cx = w / 2f, cy = h / 2f;
        float d = getResources().getDisplayMetrics().density;
        paint.setColor(color);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(strokeDp * d);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        path.reset();

        switch (type) {
            case HOME: {
                float r = s * .28f;
                path.moveTo(cx - r, cy - s * .02f);
                path.lineTo(cx, cy - r);
                path.lineTo(cx + r, cy - s * .02f);
                path.moveTo(cx - r * .78f, cy - s * .01f);
                path.lineTo(cx - r * .78f, cy + r * .72f);
                path.lineTo(cx + r * .78f, cy + r * .72f);
                path.lineTo(cx + r * .78f, cy - s * .01f);
                c.drawPath(path, paint);
                break;
            }
            case SEARCH: {
                float r = s * .20f;
                c.drawCircle(cx - s * .05f, cy - s * .05f, r, paint);
                c.drawLine(cx + r * .48f, cy + r * .48f, cx + s * .28f, cy + s * .28f, paint);
                break;
            }
            case PLAYLIST: {
                float left = cx - s * .27f, right = cx + s * .09f;
                for (int i = -1; i <= 1; i++) {
                    float y = cy + i * s * .16f;
                    c.drawLine(left, y, right, y, paint);
                }
                c.drawLine(cx + s * .17f, cy - s * .23f, cx + s * .17f, cy + s * .17f, paint);
                c.drawCircle(cx + s * .08f, cy + s * .23f, s * .09f, paint);
                break;
            }
            case HEART: {
                if (mingCuteHeart) {
                    // MingCute regular/heart.svg, Apache-2.0; normalized 24x24 original shape.
                    float u=s/24f;
                    path.moveTo(cx, cy+(5.70537f-12f)*u);
                    path.cubicTo(cx+(8.30844f-12f)*u, cy+(1.75781f-12f)*u,
                            cx+(2.88645f-12f)*u,cy+(5.22688f-12f)*u,
                            cx+(3.00181f-12f)*u,cy+(10.3707f-12f)*u);
                    path.cubicTo(cx+(3.07045f-12f)*u,cy+(13.4312f-12f)*u,
                            cx+(5.46694f-12f)*u,cy+(16.3647f-12f)*u,
                            cx+(10.1913f-12f)*u,cy+(19.1711f-12f)*u);
                    path.cubicTo(cx+(10.4665f-12f)*u,cy+(19.3345f-12f)*u,
                            cx+(10.8984f-12f)*u,cy+(19.5805f-12f)*u,
                            cx+(11.2712f-12f)*u,cy+(19.7909f-12f)*u);
                    path.cubicTo(cx+(11.7237f-12f)*u,cy+(20.0464f-12f)*u,
                            cx+(12.2763f-12f)*u,cy+(20.0464f-12f)*u,
                            cx+(12.7288f-12f)*u,cy+(19.7909f-12f)*u);
                    path.cubicTo(cx+(13.1016f-12f)*u,cy+(19.5805f-12f)*u,
                            cx+(13.5335f-12f)*u,cy+(19.3345f-12f)*u,
                            cx+(13.8087f-12f)*u,cy+(19.1711f-12f)*u);
                    path.cubicTo(cx+(18.5331f-12f)*u,cy+(16.3647f-12f)*u,
                            cx+(20.9295f-12f)*u,cy+(13.4312f-12f)*u,
                            cx+(20.9982f-12f)*u,cy+(10.3707f-12f)*u);
                    path.cubicTo(cx+(21.1136f-12f)*u,cy+(5.22688f-12f)*u,
                            cx+(15.6916f-12f)*u,cy+(1.75781f-12f)*u,
                            cx,cy+(5.70537f-12f)*u);
                } else {
                path.moveTo(cx, cy + s * .27f);
                path.cubicTo(cx - s * .34f, cy + s * .05f, cx - s * .32f, cy - s * .23f, cx - s * .13f, cy - s * .23f);
                path.cubicTo(cx - s * .02f, cy - s * .23f, cx, cy - s * .13f, cx, cy - s * .10f);
                path.cubicTo(cx, cy - s * .13f, cx + s * .02f, cy - s * .23f, cx + s * .13f, cy - s * .23f);
                path.cubicTo(cx + s * .32f, cy - s * .23f, cx + s * .34f, cy + s * .05f, cx, cy + s * .27f);
                }
                path.close();
                if (favoriteFill > .001f) {
                    // Fill grows radially from the heart's core instead of fading the whole symbol
                    // at once. This makes the favorite action read as becoming physically solid
                    // from inside → edge while keeping the outline optically stable.
                    float reveal = favoriteFill * favoriteFill * (3f - 2f * favoriteFill);
                    float pop = 1f + (float)Math.sin(reveal * Math.PI) * .028f;
                    float radius = s * (.035f + .48f * reveal);
                    int oldAlpha = paint.getAlpha();
                    paint.setStyle(Paint.Style.FILL);
                    paint.setAlpha(Math.max(1, Math.min(255, Math.round(255f * (.58f + .42f * reveal)))));
                    c.save();
                    c.scale(pop, pop, cx, cy);
                    c.clipPath(path);
                    c.drawCircle(cx, cy + s * .015f, radius, paint);
                    c.restore();
                    paint.setAlpha(oldAlpha);
                }
                paint.setStyle(Paint.Style.STROKE);
                paint.setAlpha(Math.max(90, Math.round(255f * (1f - favoriteFill * .45f))));
                c.drawPath(path, paint);
                paint.setAlpha(255);
                break;
            }
            case PLAY:
            case PAUSE: {
                drawPlaybackMorph(c, cx, cy, s, playbackMorph);
                break;
            }
            case NEXT:
            case PREV: {
                boolean rev = type == Type.PREV;
                float dir = rev ? -1f : 1f;
                paint.setStyle(Paint.Style.FILL);
                path.moveTo(cx - dir * s * .17f, cy - s * .19f);
                path.lineTo(cx + dir * s * .09f, cy);
                path.lineTo(cx - dir * s * .17f, cy + s * .19f);
                path.close();
                c.drawPath(path, paint);
                float x = cx + dir * s * .17f;
                c.drawRoundRect(new RectF(x - s * .025f, cy - s * .19f, x + s * .025f, cy + s * .19f), s * .02f, s * .02f, paint);
                break;
            }
            case PLUS: {
                c.drawLine(cx - s * .22f, cy, cx + s * .22f, cy, paint);
                c.drawLine(cx, cy - s * .22f, cx, cy + s * .22f, paint);
                break;
            }
            case BACK: {
                c.drawLine(cx + s * .18f, cy - s * .23f, cx - s * .10f, cy, paint);
                c.drawLine(cx - s * .10f, cy, cx + s * .18f, cy + s * .23f, paint);
                break;
            }
            case MUSIC: {
                c.drawLine(cx + s * .12f, cy - s * .28f, cx + s * .12f, cy + s * .10f, paint);
                c.drawLine(cx + s * .12f, cy - s * .28f, cx - s * .12f, cy - s * .22f, paint);
                c.drawCircle(cx - s * .20f, cy + s * .18f, s * .10f, paint);
                c.drawCircle(cx + s * .04f, cy + s * .12f, s * .10f, paint);
                break;
            }
            case INFO: {
                c.drawCircle(cx, cy, s * .27f, paint);
                c.drawLine(cx, cy - s * .015f, cx, cy + s * .145f, paint);
                paint.setStyle(Paint.Style.FILL);
                c.drawCircle(cx, cy - s * .13f, s * .035f, paint);
                break;
            }
            case MORE: {
                paint.setStyle(Paint.Style.FILL);
                for (int i = -1; i <= 1; i++) c.drawCircle(cx + i * s * .18f, cy, s * .035f, paint);
                break;
            }
            case CLOSE: {
                c.drawLine(cx - s * .20f, cy - s * .20f, cx + s * .20f, cy + s * .20f, paint);
                c.drawLine(cx + s * .20f, cy - s * .20f, cx - s * .20f, cy + s * .20f, paint);
                break;
            }
            case DELETE: {
                float top = cy - s * .13f;
                float bottom = cy + s * .24f;
                c.drawLine(cx - s * .15f, top, cx - s * .11f, bottom, paint);
                c.drawLine(cx + s * .15f, top, cx + s * .11f, bottom, paint);
                c.drawLine(cx - s * .11f, bottom, cx + s * .11f, bottom, paint);
                c.drawLine(cx - s * .22f, cy - s * .19f, cx + s * .22f, cy - s * .19f, paint);
                c.drawLine(cx - s * .07f, cy - s * .27f, cx + s * .07f, cy - s * .27f, paint);
                break;
            }
            case DRAG: {
                for (int i = -1; i <= 1; i++) {
                    float y = cy + i * s * .13f;
                    c.drawLine(cx - s * .20f, y, cx + s * .20f, y, paint);
                }
                break;
            }
            case REFRESH: {
                // Two opposing circular arrows; no decorative control ring.
                RectF circle = new RectF(cx - s * .225f, cy - s * .225f,
                        cx + s * .225f, cy + s * .225f);
                c.drawArc(circle, -55f, 160f, false, paint);
                c.drawArc(circle, 125f, 160f, false, paint);
                // Tangential arrowheads on the two symmetrical arc endpoints.
                float a = (float) Math.toRadians(105f);
                float bx = cx + s * .225f * (float) Math.cos(a);
                float by = cy + s * .225f * (float) Math.sin(a);
                c.drawLine(bx, by, bx - s * .008f, by - s * .114f, paint);
                c.drawLine(bx, by, bx + s * .110f, by - s * .018f, paint);
                a = (float) Math.toRadians(285f);
                bx = cx + s * .225f * (float) Math.cos(a);
                by = cy + s * .225f * (float) Math.sin(a);
                c.drawLine(bx, by, bx + s * .008f, by + s * .114f, paint);
                c.drawLine(bx, by, bx - s * .110f, by + s * .018f, paint);
                break;
            }
            case SHUFFLE: {
                float l = cx - s * .25f, r = cx + s * .23f;
                path.moveTo(l, cy - s * .15f);
                path.cubicTo(cx - s * .05f, cy - s * .15f, cx + s * .02f, cy + s * .15f, r, cy + s * .15f);
                path.moveTo(l, cy + s * .15f);
                path.cubicTo(cx - s * .05f, cy + s * .15f, cx + s * .02f, cy - s * .15f, r, cy - s * .15f);
                c.drawPath(path, paint);
                c.drawLine(r - s * .07f, cy - s * .22f, r, cy - s * .15f, paint);
                c.drawLine(r - s * .07f, cy - s * .08f, r, cy - s * .15f, paint);
                c.drawLine(r - s * .07f, cy + s * .08f, r, cy + s * .15f, paint);
                c.drawLine(r - s * .07f, cy + s * .22f, r, cy + s * .15f, paint);
                break;
            }
            case WEATHER: {
                // Sun behind a soft cloud: compact, dependency-free weather glyph.
                c.drawCircle(cx - s * .10f, cy - s * .08f, s * .12f, paint);
                for (int i = 0; i < 8; i++) {
                    double a = Math.PI * 2d * i / 8d;
                    float x1 = cx - s * .10f + (float)Math.cos(a) * s * .18f;
                    float y1 = cy - s * .08f + (float)Math.sin(a) * s * .18f;
                    float x2 = cx - s * .10f + (float)Math.cos(a) * s * .23f;
                    float y2 = cy - s * .08f + (float)Math.sin(a) * s * .23f;
                    c.drawLine(x1, y1, x2, y2, paint);
                }
                RectF cloud = new RectF(cx - s * .25f, cy + s * .01f, cx + s * .24f, cy + s * .22f);
                c.drawRoundRect(cloud, s * .10f, s * .10f, paint);
                c.drawArc(new RectF(cx - s * .14f, cy - s * .09f, cx + s * .10f, cy + s * .15f), 190f, 160f, false, paint);
                break;
            }
            case LAYERS: {
                // Open/native-style stacked cards glyph.  It belongs to Lunaxy's own line-icon
                // family instead of importing Apple-owned SF Symbols onto Android.
                RectF back = new RectF(cx - s * .22f, cy - s * .12f, cx + s * .22f, cy + s * .18f);
                c.drawRoundRect(back, s * .055f, s * .055f, paint);
                RectF front = new RectF(cx - s * .18f, cy - s * .22f, cx + s * .18f, cy + s * .08f);
                c.drawRoundRect(front, s * .055f, s * .055f, paint);
                break;
            }
            case PALETTE: {
                // Compact painter-palette outline in Lunaxy's own icon geometry.
                RectF oval = new RectF(cx - s * .27f, cy - s * .23f, cx + s * .27f, cy + s * .23f);
                c.drawOval(oval, paint);
                paint.setStyle(Paint.Style.FILL);
                c.drawCircle(cx - s * .12f, cy - s * .07f, s * .033f, paint);
                c.drawCircle(cx, cy - s * .13f, s * .033f, paint);
                c.drawCircle(cx + s * .13f, cy - s * .03f, s * .033f, paint);
                c.drawCircle(cx - s * .03f, cy + s * .10f, s * .033f, paint);
                // Small thumb indentation gives the glyph a recognisable painter-palette silhouette.
                paint.setStyle(Paint.Style.STROKE);
                c.drawArc(new RectF(cx + s * .03f, cy + s * .02f, cx + s * .25f, cy + s * .22f), 128f, 120f, false, paint);
                break;
            }
            case TUNE: {
                // Material/Lucide-inspired adjustments glyph, redrawn in Lunaxy's line language.
                float left = cx - s * .25f, right = cx + s * .25f;
                float y1 = cy - s * .18f, y2 = cy, y3 = cy + s * .18f;
                c.drawLine(left, y1, right, y1, paint);
                c.drawLine(left, y2, right, y2, paint);
                c.drawLine(left, y3, right, y3, paint);
                paint.setStyle(Paint.Style.FILL);
                c.drawCircle(cx - s * .09f, y1, s * .055f, paint);
                c.drawCircle(cx + s * .11f, y2, s * .055f, paint);
                c.drawCircle(cx - s * .02f, y3, s * .055f, paint);
                break;
            }
            case GRID: {
                // Compact four-node launcher. Secondary tools grow from this stable source.
                paint.setStyle(Paint.Style.FILL);
                float o = s * .13f, r = s * .055f;
                c.drawCircle(cx - o, cy - o, r, paint);
                c.drawCircle(cx + o, cy - o, r, paint);
                c.drawCircle(cx - o, cy + o, r, paint);
                c.drawCircle(cx + o, cy + o, r, paint);
                break;
            }
            case SPARK: {
                // Lunaxy Agent four-point star: distinct from Search/Scan while keeping the thin-line language.
                float r1 = s * .29f, r2 = s * .085f;
                path.moveTo(cx, cy - r1);
                path.lineTo(cx + r2, cy - r2);
                path.lineTo(cx + r1, cy);
                path.lineTo(cx + r2, cy + r2);
                path.lineTo(cx, cy + r1);
                path.lineTo(cx - r2, cy + r2);
                path.lineTo(cx - r1, cy);
                path.lineTo(cx - r2, cy - r2);
                path.close();
                c.drawPath(path, paint);
                paint.setStyle(Paint.Style.FILL);
                c.drawCircle(cx + s * .22f, cy - s * .23f, s * .035f, paint);
                break;
            }
            case MIC: {
                RectF capsule = new RectF(cx - s * .115f, cy - s * .28f, cx + s * .115f, cy + s * .08f);
                c.drawRoundRect(capsule, s * .12f, s * .12f, paint);
                c.drawArc(new RectF(cx - s * .22f, cy - s * .08f, cx + s * .22f, cy + s * .25f), 0f, 180f, false, paint);
                c.drawLine(cx, cy + s * .25f, cx, cy + s * .34f, paint);
                c.drawLine(cx - s * .12f, cy + s * .34f, cx + s * .12f, cy + s * .34f, paint);
                break;
            }
            case DOWNLOAD: {
                c.drawLine(cx, cy - s * .27f, cx, cy + s * .10f, paint);
                c.drawLine(cx - s * .13f, cy - s * .01f, cx, cy + s * .13f, paint);
                c.drawLine(cx + s * .13f, cy - s * .01f, cx, cy + s * .13f, paint);
                c.drawLine(cx - s * .23f, cy + s * .24f, cx + s * .23f, cy + s * .24f, paint);
                break;
            }
            case LOCK: {
                RectF body = new RectF(cx - s * .20f, cy - s * .02f, cx + s * .20f, cy + s * .25f);
                c.drawRoundRect(body, s * .05f, s * .05f, paint);
                RectF shackle = new RectF(cx - s * .13f, cy - s * .24f, cx + s * .13f, cy + s * .08f);
                c.drawArc(shackle, 190f, 160f, false, paint);
                break;
            }
            case UNLOCK: {
                RectF body = new RectF(cx - s * .20f, cy - s * .02f, cx + s * .20f, cy + s * .25f);
                c.drawRoundRect(body, s * .05f, s * .05f, paint);
                RectF shackle = new RectF(cx - s * .13f, cy - s * .25f, cx + s * .13f, cy + s * .08f);
                c.drawArc(shackle, 188f, 96f, false, paint);
                c.drawLine(cx + s * .11f, cy - s * .20f, cx + s * .23f, cy - s * .25f, paint);
                break;
            }
            case BELL: {
                // Slim notification-bell glyph used by the offline ringtone action.
                float top = cy - s * .22f;
                float left = cx - s * .19f, right = cx + s * .19f;
                RectF dome = new RectF(left, top, right, cy + s * .16f);
                c.drawArc(dome, 205f, 130f, false, paint);
                c.drawLine(left + s * .025f, cy - s * .02f, left + s * .025f, cy + s * .12f, paint);
                c.drawLine(right - s * .025f, cy - s * .02f, right - s * .025f, cy + s * .12f, paint);
                c.drawLine(left - s * .02f, cy + s * .13f, right + s * .02f, cy + s * .13f, paint);
                c.drawArc(new RectF(cx - s * .075f, cy + s * .10f, cx + s * .075f, cy + s * .26f), 12f, 156f, false, paint);
                break;
            }
            case SCAN: {
                // Audio scan: four restrained finder corners around a small music note.
                float o = s * .25f, arm = s * .10f;
                c.drawLine(cx - o, cy - o + arm, cx - o, cy - o, paint);
                c.drawLine(cx - o, cy - o, cx - o + arm, cy - o, paint);
                c.drawLine(cx + o - arm, cy - o, cx + o, cy - o, paint);
                c.drawLine(cx + o, cy - o, cx + o, cy - o + arm, paint);
                c.drawLine(cx - o, cy + o - arm, cx - o, cy + o, paint);
                c.drawLine(cx - o, cy + o, cx - o + arm, cy + o, paint);
                c.drawLine(cx + o - arm, cy + o, cx + o, cy + o, paint);
                c.drawLine(cx + o, cy + o, cx + o, cy + o - arm, paint);
                c.drawLine(cx + s * .06f, cy - s * .16f, cx + s * .06f, cy + s * .10f, paint);
                c.drawLine(cx + s * .06f, cy - s * .16f, cx - s * .07f, cy - s * .12f, paint);
                paint.setStyle(Paint.Style.FILL);
                c.drawCircle(cx - s * .11f, cy + s * .12f, s * .065f, paint);
                c.drawCircle(cx + s * .01f, cy + s * .08f, s * .065f, paint);
                break;
            }
            case LOCATE: {
                // Compact playlist locator: target ring + center dot, inspired by navigation
                // affordances while keeping Lunaxy's thin line-icon language.
                float r = s * .23f;
                c.drawCircle(cx, cy, r, paint);
                c.drawLine(cx, cy - s * .34f, cx, cy - r, paint);
                c.drawLine(cx, cy + r, cx, cy + s * .34f, paint);
                c.drawLine(cx - s * .34f, cy, cx - r, cy, paint);
                c.drawLine(cx + r, cy, cx + s * .34f, cy, paint);
                paint.setStyle(Paint.Style.FILL);
                c.drawCircle(cx, cy, s * .055f, paint);
                break;
            }
            case REPEAT:
            case REPEAT_ONE: {
                float l = cx - s * .22f, r = cx + s * .22f, t = cy - s * .14f, b = cy + s * .14f;
                path.moveTo(l + s * .05f, t);
                path.lineTo(r - s * .04f, t);
                path.cubicTo(r + s * .08f, t, r + s * .08f, b, r - s * .02f, b);
                path.moveTo(r - s * .08f, b - s * .07f);
                path.lineTo(r, b);
                path.lineTo(r - s * .08f, b + s * .07f);
                path.moveTo(r - s * .05f, b);
                path.lineTo(l + s * .04f, b);
                path.cubicTo(l - s * .08f, b, l - s * .08f, t, l + s * .02f, t);
                path.moveTo(l + s * .08f, t - s * .07f);
                path.lineTo(l, t);
                path.lineTo(l + s * .08f, t + s * .07f);
                c.drawPath(path, paint);
                if (type == Type.REPEAT_ONE) {
                    paint.setStyle(Paint.Style.FILL);
                    paint.setTextAlign(Paint.Align.CENTER);
                    paint.setTextSize(s * .25f);
                    paint.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                    c.drawText("1", cx, cy + s * .09f, paint);
                }
                break;
            }
        }
    }
    int heroColor() { return color; }

    /** Reuse the actual, current play/pause path without drawing a second button. */
    void drawHeroPlayback(Canvas canvas, float x, float y, float size, int tint) {
        paint.setColor(tint);
        drawPlaybackMorph(canvas, x, y, size, playbackMorph);
    }

    private void drawPlaybackMorph(Canvas c, float cx, float cy, float s, float progress) {
        float p = Math.max(0f, Math.min(1f, progress));
        paint.setStyle(Paint.Style.FILL);

        // Play/Pause remains one symbol, but the Full Player can expose the material hand-off:
        // the triangle softly pinches, separates into two pieces, then those pieces relax into
        // pause bars.  The same geometry runs backwards when playback resumes, so rapid taps can
        // reverse from the exact current presentation instead of swapping icons.
        float opticalCx = cx + lerp(.012f, 0f, p) * s;
        boolean fluidMorph = expressivePlaybackMorph && !SpringMotion.isReducedMotion();
        if (fluidMorph) {
            float fluid = (float) Math.sin(Math.PI * p);
            c.save();
            c.scale(1f + .018f * fluid, 1f - .042f * fluid, opticalCx, cy);
        }
        drawMorphQuad(c, opticalCx, cy, s, PLAY_LEFT, PAUSE_LEFT, p);
        drawMorphQuad(c, opticalCx, cy, s, PLAY_RIGHT, PAUSE_RIGHT, p);
        if (fluidMorph) c.restore();
    }

    private void drawMorphQuad(Canvas c, float cx, float cy, float s,
                               float[][] from, float[][] to, float progress) {
        float p = Math.max(0f, Math.min(1f, progress));
        float fluid = expressivePlaybackMorph && !SpringMotion.isReducedMotion()
                ? (float) Math.sin(Math.PI * p) : 0f;
        float side = from == PLAY_LEFT ? -1f : 1f;
        float split = side * s * .016f * fluid;
        for (int i = 0; i < 4; i++) {
            playbackMorphX[i] = cx + split + lerp(from[i][0], to[i][0], p) * s;
            playbackMorphY[i] = cy + lerp(from[i][1], to[i][1], p) * s;
        }

        // Pause bars in the reference treatment have softened ends rather than hard rectangle
        // corners. Grow that softness during the morph so Play remains optically crisp while the
        // two separated pieces become pill-like bars. No temporary arrays are allocated per frame.
        float roundDistance = s * .040f * p;
        path.reset();
        boolean started = false;
        for (int i = 0; i < 4; i++) {
            int prev = (i + 3) & 3;
            int next = (i + 1) & 3;
            float vx = playbackMorphX[i], vy = playbackMorphY[i];
            float inX = playbackMorphX[prev] - vx, inY = playbackMorphY[prev] - vy;
            float outX = playbackMorphX[next] - vx, outY = playbackMorphY[next] - vy;
            float inLen = (float) Math.hypot(inX, inY);
            float outLen = (float) Math.hypot(outX, outY);
            float d = Math.min(roundDistance, Math.min(inLen, outLen) * .32f);
            float sx = inLen > .001f ? vx + inX / inLen * d : vx;
            float sy = inLen > .001f ? vy + inY / inLen * d : vy;
            float ex = outLen > .001f ? vx + outX / outLen * d : vx;
            float ey = outLen > .001f ? vy + outY / outLen * d : vy;
            if (!started) { path.moveTo(sx, sy); started = true; }
            else path.lineTo(sx, sy);
            if (d > .001f) path.quadTo(vx, vy, ex, ey);
            else path.lineTo(vx, vy);
        }
        path.close();
        c.drawPath(path, paint);
    }

    private static float lerp(float a, float b, float t) { return a + (b-a)*t; }

}
