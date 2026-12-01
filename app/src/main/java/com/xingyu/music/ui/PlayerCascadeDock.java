package com.xingyu.music.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;

/**
 * V122 full-player progressive disclosure. The four existing action views keep their
 * original listeners and glyph animations; only their presentation is driven here.
 * Motion uses one interruptible master progress, as in the Home FluidToolDock.
 */
public final class PlayerCascadeDock extends FrameLayout {
    private final FrameLayout favorite;
    private final IconView heart;
    private final BloomGlyph bloom;
    private final View[] actions = new View[4];
    private final int[] ordering = {1, 2, 0, 3}; // left inner, right inner, left outer, right outer
    private float progress;
    private boolean expanded;
    private boolean fullMode;
    private ValueAnimator animator;

    public PlayerCascadeDock(Context context, FrameLayout favoriteButton, IconView heartIcon,
                             View mode, View desktop, View add, View queue, int bloomColor) {
        super(context);
        setClipChildren(false);
        setClipToPadding(false);
        favorite = favoriteButton;
        heart = heartIcon;
        actions[0] = mode;
        actions[1] = desktop;
        actions[2] = add;
        actions[3] = queue;
        // V129: the compact fan is a 48dp-high hit row; only full overview
        // returns to the original 58dp tap-row height.
        for (View action : actions) {
            addView(action, new FrameLayout.LayoutParams(Ui.dp(context, 48), Ui.dp(context, 48), Gravity.CENTER));
        }
        addView(favorite, new FrameLayout.LayoutParams(Ui.dp(context, 52), Ui.dp(context, 48), Gravity.CENTER));
        bloom = new BloomGlyph(context, bloomColor);
        favorite.addView(bloom, Ui.frame(Ui.dp(context, 38), Ui.dp(context, 38), Gravity.CENTER));
        setPresentation(0f);
    }

    public boolean isExpanded() { return expanded; }
    public boolean isFullMode() { return fullMode; }
    public void setFullMode(boolean full) {
        if (animator != null) { animator.cancel(); animator = null; }
        fullMode = full;
        expanded = false;
        // The heart stays a real 48dp touch target in compact mode, rather
        // than a clipped 58dp child inside a smaller parent.
        android.widget.FrameLayout.LayoutParams favoriteP =
                (android.widget.FrameLayout.LayoutParams) favorite.getLayoutParams();
        favoriteP.height = Ui.dp(getContext(), full ? 58 : 48);
        favorite.setLayoutParams(favoriteP);
        if (full) {
            actions[1].setLayoutParams(new android.widget.FrameLayout.LayoutParams(
                    Ui.dp(getContext(), 42), Ui.dp(getContext(), 58), Gravity.START | Gravity.CENTER_VERTICAL));
            actions[2].setLayoutParams(new android.widget.FrameLayout.LayoutParams(
                    Ui.dp(getContext(), 50), Ui.dp(getContext(), 58), Gravity.END | Gravity.CENTER_VERTICAL));
        } else {
            actions[1].setLayoutParams(new android.widget.FrameLayout.LayoutParams(
                    Ui.dp(getContext(), 48), Ui.dp(getContext(), 48), Gravity.CENTER));
            actions[2].setLayoutParams(new android.widget.FrameLayout.LayoutParams(
                    Ui.dp(getContext(), 48), Ui.dp(getContext(), 48), Gravity.CENTER));
        }
        setPresentation(0f);
    }
    public boolean isSettledExpanded() { return expanded && progress > .985f; }
    public void collapse(boolean animate) { setExpanded(false, animate); }
    public void setExpanded(boolean value, boolean animate) {
        if (fullMode) return; // Full view has no diamond disclosure state.
        expanded = value;
        favorite.setContentDescription(value ? "收藏歌曲；长按收起功能" : "展开播放操作；展开后点击收藏歌曲");
        if (animator != null) { animator.cancel(); animator = null; }
        final float target = value ? 1f : 0f;
        if (!animate || SpringMotion.isReducedMotion()) { setPresentation(target); return; }
        if (Math.abs(target-progress)<.001f) { setPresentation(target); return; }
        animator = ValueAnimator.ofFloat(progress, target);
        animator.setDuration(Math.max(180L, Math.round(620f * Math.abs(target-progress))));
        animator.setInterpolator(t -> t);
        animator.addUpdateListener(a -> setPresentation((float)a.getAnimatedValue()));
        animator.start();
    }

    private static float clamp(float x) { return Math.max(0f, Math.min(1f, x)); }
    private static float smooth(float x) { x = clamp(x); return x*x*(3-2*x); }
    private static float easeOut(float x) { x = clamp(x); float y=1-x; return 1-y*y*y; }

    private void setPresentation(float p) {
        progress = clamp(p);
        if (fullMode) {
            // Restore the old desktop-lyrics / heart / plus geometric anchors.
            // Mode and queue have been reparented to the control-row edge slots.
            bloom.setVisibility(INVISIBLE);
            heart.setAlpha(1f);
            favorite.setAlpha(1f);
            favorite.setEnabled(true);
            favorite.setTranslationX(0f);
            favorite.setScaleX(1f); favorite.setScaleY(1f);
            for (int i = 0; i < actions.length; i++) {
                View child = actions[i];
                child.setVisibility(VISIBLE);
                child.setEnabled(true);
                child.setAlpha(1f);
                child.setTranslationX(0f); child.setTranslationY(0f);
                child.setScaleX(1f); child.setScaleY(1f);
            }
            favorite.setContentDescription("收藏歌曲");
            return;
        }
        // Restores the sharp concave diamond when returning from full mode.
        bloom.setVisibility(VISIBLE);
        float shape = smooth(progress);
        bloom.setMorph(shape);
        // The original IconView is still the final heart: its fill/burst state
        // machine remains untouched and is only crossfaded after the star opens.
        float reveal = smooth((progress-.63f)/.32f);
        heart.setAlpha(reveal);
        bloom.setAlpha(1f-reveal);
        int w = getWidth();
        if (w <= 0) w = getResources().getDisplayMetrics().widthPixels - Ui.dp(getContext(),40);
        float outer = Math.max(Ui.dp(getContext(), 99), w / 2f - Ui.dp(getContext(), 26));
        float inner = outer * .51f;
        float[] offsets = {-outer, -inner, inner, outer};
        for (int k=0;k<ordering.length;k++) {
            int i=ordering[k];
            View child=actions[i];
            // Adjacent motions overlap; reversal automatically unwinds in the
            // opposite order even when a second tap interrupts the first.
            float local = easeOut((progress-(.025f+.13f*k))/.63f);
            child.setVisibility(local < .004f ? INVISIBLE : VISIBLE);
            child.setEnabled(progress > .92f);
            child.setAlpha(smooth(local*1.28f));
            float scale=.90f+.10f*local;
            child.setScaleX(scale);
            child.setScaleY(scale);
            child.setTranslationX(offsets[i]*local);
        }
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w,h,oldw,oldh);
        setPresentation(progress);
    }

    /**
     * V127: a solid, pearl-white four-point sparkle, not a pen-stroke diamond.
     * All four concave sides continuously widen into the heart. The *existing*
     * IconView heart takes over near the end, retaining original V121 slim glyph,
     * favorite fill and particle burst. Only the closed bloom has a twinkle.
     * This view never captures touch; its 38dp canvas sits inside the existing
     * 52 x 58dp button target.
     */
    private static final class BloomGlyph extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final int heartColor;
        private float morph;
        private float pulse;
        private ValueAnimator shimmer;
        private static final float[][] STAR = {
            {0f,-.345f},
            {.040f,-.105f,.105f,-.040f,.345f,0f},
            {.105f,.040f,.040f,.105f,0f,.345f},
            {-.040f,.105f,-.105f,.040f,-.345f,0f},
            {-.105f,-.040f,-.040f,-.105f,0f,-.345f}
        };
        private static final float[][] HEART = {
            {0f,-.10f},
            {.02f,-.23f,.13f,-.23f,.235f,-.16f},
            {.34f,-.05f,.29f,.11f,0f,.27f},
            {-.29f,.11f,-.34f,-.05f,-.235f,-.16f},
            {-.13f,-.23f,-.02f,-.23f,0f,-.10f}
        };
        BloomGlyph(Context c, int tint) {
            super(c);
            heartColor = 0xffff6d91; // soft warm-red bloom; original favorite still owns final hue
            setClickable(false);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            paint.setStyle(Paint.Style.FILL);
            glow.setStyle(Paint.Style.FILL);
        }
        void setMorph(float fraction) {
            morph=clamp(fraction);
            updateShimmer();
            invalidate();
        }
        private void updateShimmer() {
            boolean run = isAttachedToWindow() && getVisibility()==VISIBLE
                    && morph<.025f && !SpringMotion.isReducedMotion();
            if (!run) {
                if (shimmer!=null) { shimmer.cancel(); shimmer=null; }
                pulse=0f;
                return;
            }
            if (shimmer!=null) return;
            shimmer=ValueAnimator.ofFloat(0f,1f,0f);
            shimmer.setDuration(1900L);
            shimmer.setRepeatCount(ValueAnimator.INFINITE);
            shimmer.setInterpolator(t -> t*t*(3f-2f*t));
            shimmer.addUpdateListener(a -> { pulse=(float)a.getAnimatedValue(); invalidate(); });
            shimmer.start();
        }
        @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); updateShimmer(); }
        @Override protected void onDetachedFromWindow() {
            if (shimmer!=null) { shimmer.cancel(); shimmer=null; }
            super.onDetachedFromWindow();
        }
        @Override public void setVisibility(int visibility) {
            super.setVisibility(visibility);
            updateShimmer();
        }
        private float at(int segment,int index) {
            return STAR[segment][index]*(1f-morph)+HEART[segment][index]*morph;
        }
        @Override protected void onDraw(Canvas c) {
            super.onDraw(c);
            float s=Math.min(getWidth(),getHeight());
            float cx=getWidth()/2f, cy=getHeight()/2f;
            path.reset();
            path.moveTo(cx+at(0,0)*s,cy+at(0,1)*s);
            for (int i=1;i<=4;i++) path.cubicTo(
                cx+at(i,0)*s,cy+at(i,1)*s,
                cx+at(i,2)*s,cy+at(i,3)*s,
                cx+at(i,4)*s,cy+at(i,5)*s);
            path.close();
            // A quiet low-frequency flash; smaller solid body than old outlined symbol.
            float twinkle=pulse*(1f-smooth(morph/.25f));
            int shine=(int)(34f+52f*twinkle);
            float boost=1f+.08f*twinkle;
            c.save(); c.scale(boost,boost,cx,cy);
            glow.setColor(android.graphics.Color.argb(shine,232,246,255));
            c.save(); c.scale(1.23f,1.23f,cx,cy); c.drawPath(path,glow); c.restore();
            float blend=smooth(morph);
            int hr=android.graphics.Color.red(heartColor);
            int hg=android.graphics.Color.green(heartColor);
            int hb=android.graphics.Color.blue(heartColor);
            int color=android.graphics.Color.rgb(
                    Math.round(255+(hr-255)*blend),
                    Math.round(255+(hg-255)*blend),
                    Math.round(255+(hb-255)*blend));
            paint.setColor(color);
            paint.setAlpha((int)(241f+14f*twinkle));
            c.drawPath(path,paint);
            c.restore();
        }
    }
}
