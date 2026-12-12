package com.xingyu.music.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.view.View;
import android.view.animation.PathInterpolator;

/**
 * Top-origin version of FMV's static sheet. The real Agent surface moves once,
 * with no preview, clipping or changes to the page/player underneath it.
 */
public final class AgentPullTransition {
    private static final PathInterpolator ENTER = new PathInterpolator(.18f, .88f, .28f, 1f);
    private static final PathInterpolator EXIT = new PathInterpolator(.32f, .01f, .72f, .55f);
    private final View.OnLayoutChangeListener resize = (v, l, t, r, b, ol, ot, or, ob) -> render();
    private View panel, page;
    private boolean targetOpen, wasFocusableInTouchMode;
    private int pageAccessibility, panelAccessibility;
    private float progress;
    private ValueAnimator animator;

    public boolean ownsPanel() { return panel != null; }
    public boolean isSettling() { return animator != null; }

    public void open(View agent, View source) {
        if (ownsPanel()) return;
        panel = agent;
        page = source;
        pageAccessibility = page.getImportantForAccessibility();
        panelAccessibility = panel.getImportantForAccessibility();
        wasFocusableInTouchMode = panel.isFocusableInTouchMode();
        panel.animate().cancel();
        panel.setScaleX(1f);
        panel.setScaleY(1f);
        panel.setFocusableInTouchMode(true);
        panel.addOnLayoutChangeListener(resize);
        // A GONE panel can still have zero height on first use. Position it
        // above the live viewport BEFORE exposing it, then follow actual layout.
        progress = 0f;
        panel.setTranslationY(-Math.max(page.getHeight(), panel.getHeight()));
        panel.setAlpha(1f);
        panel.setVisibility(View.VISIBLE);
        panel.requestFocus(); // The surface, never the text editor.
        settle(true);
    }

    /** Retarget back/launch requests from the current position, without restarting on duplicates. */
    public void settle(boolean open) {
        if (panel == null || open == targetOpen) return;
        cancelAnimator();
        targetOpen = open;
        page.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        panel.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        float remaining = open ? 1f - progress : progress;
        if (remaining < .001f || SpringMotion.isReducedMotion() || !ValueAnimator.areAnimatorsEnabled()) {
            finish();
            return;
        }
        ValueAnimator next = ValueAnimator.ofFloat(progress, open ? 1f : 0f);
        animator = next;
        next.setDuration(Math.max(90L, Math.round((open ? 330f : 260f) * remaining)));
        next.setInterpolator(open ? ENTER : EXIT);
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

    /** Complete to the committed endpoint on focus loss or backgrounding. */
    public void finish() {
        if (panel == null) return;
        cancelAnimator();
        progress = targetOpen ? 1f : 0f;
        // Hide before resetting the transform so a closed sheet never flashes in place.
        if (!targetOpen) panel.setVisibility(View.GONE);
        panel.setTranslationY(0f);
        panel.setImportantForAccessibility(panelAccessibility);
        if (!targetOpen) {
            panel.removeOnLayoutChangeListener(resize);
            panel.setFocusableInTouchMode(wasFocusableInTouchMode);
            panel.setAlpha(0f);
            page.setImportantForAccessibility(pageAccessibility);
            page = panel = null;
        }
    }

    private void render() {
        if (panel == null || animator == null) return;
        int height = panel.getHeight() > 0 ? panel.getHeight() : page.getHeight();
        panel.setTranslationY(-height * (1f - progress));
    }
}
