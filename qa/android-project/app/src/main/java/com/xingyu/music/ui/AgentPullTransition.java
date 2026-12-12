package com.xingyu.music.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.graphics.Outline;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.animation.PathInterpolator;

/**
 * A top-anchored mask over the real, full-sized Agent surface. No snapshot, layout
 * animation or page replacement. The live page underneath follows the same edge
 * at lower velocity; history, player/lyrics and glass keep their own view trees.
 */
public final class AgentPullTransition extends ViewOutlineProvider {
    private static final PathInterpolator ENTER = new PathInterpolator(.16f, .78f, .20f, 1f);
    private static final PathInterpolator EXIT = new PathInterpolator(.68f, .04f, .30f, .96f);
    private final Rect clip = new Rect();
    private final View.OnLayoutChangeListener resize = (v, l, t, r, b, ol, ot, or, ob) -> render();
    private View panel, page;
    private ViewOutlineProvider originalOutline;
    private Rect originalClip;
    private boolean originalClipToOutline, dragging, targetOpen, reduced;
    private int pageAccessibility, panelAccessibility;
    private float density, pageY, start, progress, corner;
    private ValueAnimator animator;

    public boolean ownsPanel() { return panel != null; }
    public boolean isDragging() { return dragging; }
    public boolean isSettling() { return animator != null; }
    public boolean isClosing() { return animator != null && !targetOpen; }

    /** A second pull while closing retargets from the actual presentation edge. */
    public void begin(View agent, View source, float screenDensity) {
        cancelAnimator();
        if (panel == null) {
            panel = agent;
            page = source;
            density = screenDensity;
            originalOutline = panel.getOutlineProvider();
            originalClipToOutline = panel.getClipToOutline();
            originalClip = panel.getClipBounds();
            pageY = page.getTranslationY();
            pageAccessibility = page.getImportantForAccessibility();
            panelAccessibility = panel.getImportantForAccessibility();
            panel.addOnLayoutChangeListener(resize);
            panel.animate().cancel();
            panel.setScaleX(1f);
            panel.setScaleY(1f);
            panel.setAlpha(1f);
        }
        reduced = SpringMotion.isReducedMotion() || !ValueAnimator.areAnimatorsEnabled();
        dragging = true;
        targetOpen = false;
        start = progress;
        panel.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        panel.setOutlineProvider(this);
        panel.setClipToOutline(true);
        render();
        panel.setVisibility(View.VISIBLE);
    }

    public void drag(float travelDp) {
        if (!dragging || reduced) return;
        // The first 78% is exactly 1:1; the last part resists overscroll.
        float raw = start + travelDp * density / Math.max(1, page.getHeight());
        float knee = Math.max(start, .78f);
        float left = Math.max(.0001f, 1f - knee);
        progress = raw <= knee ? raw : Math.min(1f, knee + left * (1f - (float) Math.exp(-(raw - knee) / left)));
        render();
    }

    public void settle(boolean open, float velocityDpPerMs) {
        if (panel == null) return;
        boolean wasDragging = dragging;
        cancelAnimator();
        dragging = false;
        targetOpen = open;
        if (open) page.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        else panel.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        float remaining = open ? 1f - progress : progress;
        if (remaining < .001f || reduced || SpringMotion.isReducedMotion() || !ValueAnimator.areAnimatorsEnabled()) {
            finish();
            return;
        }
        panel.setOutlineProvider(this);
        panel.setClipToOutline(true);
        float speed = Math.max(0f, Math.min(3f, velocityDpPerMs));
        long duration = open ? Math.round((165f + 310f * remaining) / (1f + .12f * speed))
                : Math.round(145f + 250f * remaining);
        ValueAnimator next = ValueAnimator.ofFloat(progress, open ? 1f : 0f);
        animator = next;
        next.setDuration(duration);
        next.setInterpolator(open || wasDragging ? ENTER : EXIT);
        next.addUpdateListener(a -> {
            if (animator != a) return;
            progress = (float) a.getAnimatedValue();
            render();
        });
        next.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator ended) {
                if (animator != ended) return;
                animator = null;
                finish();
            }
        });
        next.start();
    }

    private void cancelAnimator() {
        ValueAnimator old = animator;
        animator = null;
        if (old != null) old.cancel();
    }

    /** Backgrounding, focus loss and cancel must not leave a half-open pane. */
    public void finish() {
        if (panel == null) return;
        cancelAnimator();
        dragging = false;
        progress = targetOpen ? 1f : 0f;
        if (!targetOpen) panel.setVisibility(View.GONE);
        page.setTranslationY(pageY);
        panel.setTranslationY(0f);
        panel.setClipBounds(originalClip);
        panel.setClipToOutline(originalClipToOutline);
        panel.setOutlineProvider(originalOutline);
        panel.setImportantForAccessibility(panelAccessibility);
        if (!targetOpen) {
            panel.removeOnLayoutChangeListener(resize);
            panel.setAlpha(0f);
            page.setImportantForAccessibility(pageAccessibility);
            page = panel = null;
        }
    }

    private void render() {
        if (panel == null || (!dragging && animator == null)) return;
        int width = panel.getWidth() > 0 ? panel.getWidth() : page.getWidth();
        int height = panel.getHeight() > 0 ? panel.getHeight() : page.getHeight();
        float visible = height * progress;
        float lift = Math.min(12f * density, height * .025f) * (1f - progress);
        // Compensate the shallow content lift so the bottom edge tracks the fingers.
        int edge = progress <= 0f ? 0 : Math.min(height, (int) Math.ceil(visible + lift));
        corner = Math.max(0f, Math.min(26f * density, Math.min(visible * .34f, (height - visible) * .50f)));
        clip.set(0, 0, width, edge);
        panel.setTranslationY(-lift);
        panel.setClipBounds(clip);
        panel.invalidateOutline();
        page.setTranslationY(pageY + visible * .16f);
    }

    @Override public void getOutline(View view, Outline outline) {
        if (clip.isEmpty()) outline.setEmpty();
        else outline.setRoundRect(0, -(int) Math.ceil(corner), clip.right, clip.bottom, corner);
    }
}
