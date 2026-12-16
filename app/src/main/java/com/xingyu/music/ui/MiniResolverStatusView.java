package com.xingyu.music.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.os.SystemClock;
import android.graphics.Rect;
import android.graphics.RectF;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.xingyu.music.model.PlaybackResolverProgress;
import com.xingyu.music.model.PlaybackResolverProgress.Phase;
import com.xingyu.music.model.PlaybackResolverProgress.State;

/** Shared playback status: positioned above Mini, or centered in the detail header. */
public final class MiniResolverStatusView extends LinearLayout {
    private final AgentStatusMorphView mark;
    private final TextView text;
    private final Runnable refresh = this::render;
    private State bound = PlaybackResolverProgress.EMPTY;
    private Phase rendered = Phase.IDLE;
    private long shownSelection = -1L;
    private boolean rendering = true, fading;
    private int animationToken;
    private View anchor, locator, detailScreen, detailSlot;
    private final int[] rootXY = new int[2], anchorXY = new int[2], slotXY = new int[2];
    private final Rect visibleSlot = new Rect();
    private final RectF endpointsStart = new RectF(), endpointsEnd = new RectF();
    private Runnable backdropChanged;
    private float playerProgress;
    private boolean inTransit;
    private ValueAnimator alignmentMotion;
    private float centerFraction;
    private boolean anchorVisible;
    private ViewTreeObserver observer;
    private final ViewTreeObserver.OnPreDrawListener trackAnchor = () -> {
        boolean visible = canSeeAnchor();
        if (anchorVisible != visible) {
            anchorVisible = visible;
            render();
        }
        alignToAnchor();
        return true;
    };

    public MiniResolverStatusView(Context context) {
        super(context);
        setOrientation(HORIZONTAL);
        int side = Ui.dp(context, 8);
        setPadding(side, 0, side, 0);
        setGravity(Gravity.CENTER_VERTICAL);
        setClickable(false);
        setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        setVisibility(GONE);
        mark = new AgentStatusMorphView(context);
        mark.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        addView(mark, Ui.lp(Ui.dp(context, 12), Ui.dp(context, 14)));
        text = Ui.text(context, "", 10f, Ui.TEXT_2, false);
        text.setIncludeFontPadding(false);
        text.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        text.setSingleLine(true);
        text.setEllipsize(TextUtils.TruncateAt.END);
        text.setMaxWidth(Ui.dp(context, 100));
        text.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams lp = Ui.lp(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT);
        lp.setMarginStart(Ui.dp(context, 4));
        addView(text, lp);
        refreshColors();
    }

    public void anchorTo(View mini, View playlistLocator) {
        anchor = mini;
        locator = playlistLocator;
    }

    /** The same root-layer view owns the glyph, timer and lens across both surfaces. */
    public void setDetailAnchor(View screen, View slot) {
        detailScreen = screen;
        detailSlot = slot;
    }

    public void setBackdropChangedListener(Runnable listener) { backdropChanged = listener; }

    public boolean needsDetailBackdrop() {
        // Don't record a second full-screen layer while the lens is still near Mini.
        // The existing lens stays live and starts sampling the full player near landing.
        return getVisibility() == VISIBLE && (inTransit
                ? playerProgress >= .62f : detailScreen != null && detailScreen.isShown());
    }

    /** The existing player gesture/hero clock is the only source of spatial progress. */
    public void setPlayerFlight(boolean travelling, float progress) {
        boolean changed = travelling != inTransit;
        inTransit = travelling;
        playerProgress = Math.max(0f, Math.min(1f, progress));
        if (changed && backdropChanged != null) backdropChanged.run();
        alignToAnchor();
    }

    private boolean detailActive() { return detailScreen != null && detailScreen.isShown(); }

    private boolean detailInViewport() {
        return detailSlot != null && detailSlot.getHeight() > 0
                && detailSlot.getLocalVisibleRect(visibleSlot)
                && visibleSlot.top <= (detailSlot.getHeight() - getHeight()) / 2
                && visibleSlot.bottom >= (detailSlot.getHeight() + getHeight()) / 2;
    }

    private boolean placeMini(RectF out) {
        if (anchor == null || anchor.getWidth() <= 0 || !(getParent() instanceof View root)) return false;
        root.getLocationInWindow(rootXY);
        anchor.getLocationInWindow(anchorXY);
        float left = anchorXY[0] - rootXY[0];
        float top = anchorXY[1] - rootXY[1];
        float width = anchor.getWidth() * anchor.getScaleX();
        float right = left + width;
        float badgeLeft = right - getWidth() - Math.max(0f,width-getWidth()) * .5f * centerFraction;
        float badgeBottom = top - Ui.dp(getContext(), 10);
        out.set(badgeLeft, badgeBottom-getHeight(), badgeLeft+getWidth(), badgeBottom);
        return true;
    }

    private boolean placeDetail(RectF out) {
        if (detailSlot == null || detailSlot.getWidth() <= 0 || detailSlot.getHeight() <= 0 ||
                (!inTransit && !detailInViewport()) || !(getParent() instanceof View root)) return false;
        root.getLocationInWindow(rootXY);
        detailSlot.getLocationInWindow(slotXY);
        float left = slotXY[0] - rootXY[0] + (detailSlot.getWidth() - getWidth()) * .5f;
        float top = slotXY[1] - rootXY[1] + (detailSlot.getHeight() - getHeight()) * .5f;
        out.set(left, top, left + getWidth(), top + getHeight());
        return true;
    }

    public void refreshColors() {
        text.setTextColor(Ui.TEXT_2);

    }

    private boolean canSeeAnchor() {
        boolean mini = anchor != null && anchor.isShown() && (inTransit || anchor.getAlpha() > .05f);
        boolean detail = detailActive() && (inTransit ? detailSlot != null : detailInViewport());
        return inTransit ? mini || detail : (detailActive() ? detail : mini);
    }

    private void alignToAnchor() {
        float lift = 0f;
        if (anchorVisible && getVisibility() == VISIBLE && getWidth() > 0) {
            boolean mini = (inTransit || !detailActive()) && placeMini(endpointsStart);
            boolean detail = (inTransit || detailActive()) && placeDetail(endpointsEnd);
            if (mini || detail) {
                RectF source = mini ? endpointsStart : endpointsEnd;
                RectF target = detail ? endpointsEnd : source;
                float p = !mini || !inTransit ? 1f : playerProgress;
                float x = source.left + (target.left-source.left)*p;
                float y = source.top + (target.top-source.top)*p;
                if (getX() != x) setX(x);
                if (getY() != y) setY(y);
                if (mini && !inTransit && locator != null && locator.isShown()) {
                    locator.getLocationInWindow(slotXY);
                    float locateX = slotXY[0]-rootXY[0];
                    if (locateX+locator.getWidth() > x && locateX < x+getWidth()) {
                        float unshiftedBottom = slotXY[1]-rootXY[1]+locator.getHeight()-locator.getTranslationY();
                        lift = Math.max(0f, unshiftedBottom-y+Ui.dp(getContext(),6));
                    }
                }
            }
        }
        if (locator != null && locator.getTranslationY() != -lift) locator.setTranslationY(-lift);
    }

    public void bind(State next) {
        if (next == null) next = PlaybackResolverProgress.EMPTY;
        if (bound.selection() != next.selection()) clearImmediately();
        bound = next;
        render();
    }

    public void setRendering(boolean enabled) {
        rendering = enabled;
        render();
    }

    private boolean mayShow() {
        return rendering && isAttachedToWindow() && canSeeAnchor()
                && getWindowVisibility() == VISIBLE;
    }

    private boolean reduced() {
        return SpringMotion.isReducedMotion() || !ValueAnimator.areAnimatorsEnabled();
    }

    private void render() {
        removeCallbacks(refresh);
        if (!mayShow() || bound.phase() == Phase.IDLE) {
            clearImmediately();
            return;
        }
        long now = SystemClock.uptimeMillis();
        boolean participating = shownSelection == bound.selection() && getVisibility() == VISIBLE && !fading;
        if (bound.terminal()) {
            long until = bound.changedAtMs() + (bound.phase() == Phase.PLAYED
                    ? PlaybackResolverProgress.SUCCESS_HOLD_MS : PlaybackResolverProgress.FAILURE_HOLD_MS);
            if (now >= until) { withdraw(); return; }
            // If resolution was so quick it never needed a status line, don't flash a check.
            if (bound.phase() == Phase.PLAYED && !participating) return;
            show();
            if (rendered != bound.phase()) {
                if (rendered == Phase.IDLE) mark.restart();
                setLabel(bound.phase());
                mark.finish(bound.phase() == Phase.PLAYED);
                if (bound.phase() == Phase.PLAYED) centerMiniSuccess();
            }
            postDelayed(refresh, Math.max(1L, until - now));
            return;
        }

        if (!participating) {
            long revealAt = bound.startedAtMs() + PlaybackResolverProgress.REVEAL_DELAY_MS;
            // A fast real Media3 start can remain silent while the advancement check is pending.
            if (bound.nativeStartedAtMs() >= 0 && bound.nativeStartedAtMs() < revealAt) return;
            if (now < revealAt) { postDelayed(refresh, revealAt - now); return; }
        }
        show();
        if (rendered == Phase.PLAYED || rendered == Phase.FAILED || rendered == Phase.IDLE) {
            resetAlignment();
            mark.restart();
        }
        if (rendered != bound.phase()) setLabel(bound.phase());
    }

    private void centerMiniSuccess() {
        if (anchor == null) return;
        if (reduced()) {
            centerFraction = 1f;
            alignToAnchor();
            return;
        }
        if (alignmentMotion != null) alignmentMotion.cancel();
        alignmentMotion = ValueAnimator.ofFloat(centerFraction, 1f);
        alignmentMotion.setDuration(220L);
        alignmentMotion.setInterpolator(SpringMotion.TAB_PAGE);
        alignmentMotion.addUpdateListener(a -> {
            centerFraction = (float) a.getAnimatedValue();
            alignToAnchor();
        });
        alignmentMotion.start();
    }

    private void resetAlignment() {
        if (alignmentMotion != null) {
            alignmentMotion.cancel();
            alignmentMotion = null;
        }
        centerFraction = 0f;
    }

    private void setLabel(Phase phase) {
        rendered = phase;
        String shortText, spoken;
        switch (phase) {
            case FINDING: shortText = "找音源"; spoken = "正在寻找可播放音源"; break;
            case VERIFYING: shortText = "核验中"; spoken = "正在核验和准备音频"; break;
            case SWITCHING: shortText = "换线路"; spoken = "正在尝试另一条播放线路"; break;
            case PLAYED: shortText = "已起播"; spoken = "已确认开始播放"; break;
            case FAILED: shortText = "播放失败"; spoken = "这首歌暂时无法播放"; break;
            default: shortText = ""; spoken = ""; break;
        }
        text.setText(shortText);
        setContentDescription(spoken);
    }

    private void show() {
        if (getVisibility() == VISIBLE && !fading) return;
        ++animationToken;
        boolean wasVisible = getVisibility() == VISIBLE;
        animate().cancel();
        fading = false;
        shownSelection = bound.selection();
        setVisibility(VISIBLE);
        if (backdropChanged != null) backdropChanged.run();
        if (reduced()) {
            setAlpha(1f);
        } else {
            if (!wasVisible) setAlpha(0f);
            animate().alpha(1f).setDuration(150L).setInterpolator(SpringMotion.SNAPPY).start();
        }
    }

    private void withdraw() {
        if (fading || getVisibility() != VISIBLE) return;
        if (reduced()) { clearImmediately(); return; }
        final int token = ++animationToken;
        animate().cancel();
        fading = true;
        animate().alpha(0f).setDuration(155L).setInterpolator(SpringMotion.SNAPPY)
                .withEndAction(() -> { if (token == animationToken) clearImmediately(); }).start();
    }

    private void clearImmediately() {
        removeCallbacks(refresh);
        if (getVisibility() != GONE || fading) {
            ++animationToken;
            animate().cancel();
            setVisibility(GONE);
            setAlpha(1f);
            if (backdropChanged != null) backdropChanged.run();
        }
        resetAlignment();
        rendered = Phase.IDLE;
        fading = false;
        shownSelection = -1L;
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        observer = getViewTreeObserver();
        observer.addOnPreDrawListener(trackAnchor);
        anchorVisible = canSeeAnchor();
        render();
    }

    @Override protected void onDetachedFromWindow() {
        if (observer != null && observer.isAlive()) observer.removeOnPreDrawListener(trackAnchor);
        observer = null;
        if (locator != null) locator.setTranslationY(0f);
        clearImmediately();
        super.onDetachedFromWindow();
    }
}
