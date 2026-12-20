package com.xingyu.music.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * Inline Agent activity row. It sits directly under the user's prompt like a commercial AI chat:
 * lattice status + elapsed time, with observable tool details available on demand.
 *
 * R11 disclosure motion follows Fluid Motion Vault 2.8.0:
 * - FMV-DISCLOSURE-CASCADE-001: measured drawer + capped row stagger + reverse collapse.
 * - Tapping the status summary toggles details directly without a visible chevron.
 */
public final class AgentTraceCard extends LinearLayout {
    public enum State { RUNNING, DONE, FAILED, INFO }

    private static final Interpolator DRAWER_OPEN = new PathInterpolator(.18f, .82f, .22f, 1f);
    private static final Interpolator DRAWER_CLOSE = new PathInterpolator(.28f, .62f, .30f, 1f);
    private static final Interpolator ROW_OPEN = new PathInterpolator(.18f, .86f, .25f, 1f);
    private static final Interpolator ROW_CLOSE = new PathInterpolator(.36f, 0f, .70f, .34f);

    private final LatticeLoaderView lattice;
    private final LinearLayout detailWrap;
    LinearLayout detailSurface() { return detailWrap; }
    private final LinearLayout detailRowsHost;
    // Real tool events remain visible while collapsed; each can independently disclose args/results.
    private final LinearLayout timelineHost;
    private final ArrayList<AgentToolTimelineRow> toolSteps = new ArrayList<>();
    private final ArrayList<TextView> detailRows = new ArrayList<>();
    private final ArrayList<String> detailLines = new ArrayList<>();
    private boolean expanded;
    private String currentLabel = "";
    private ValueAnimator disclosureAnimator;
    private int disclosureGeneration;

    public AgentTraceCard(Context context, String titleText, String summaryText, String detailText, State state) {
        super(context);
        setOrientation(VERTICAL);
        setPadding(Ui.dp(context, 4), Ui.dp(context, 2), Ui.dp(context, 4), Ui.dp(context, 2));
        setBackgroundColor(Color.TRANSPARENT);
        setClickable(true);
        setFocusable(true);

        LinearLayout head = Ui.row(context);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Ui.dp(context, 6), Ui.dp(context, 2), Ui.dp(context, 3), Ui.dp(context, 2));

        lattice = new LatticeLoaderView(context);
        lattice.setAccent(Ui.mix(Ui.CYAN, Ui.PURPLE, .42f));
        head.addView(lattice, new LinearLayout.LayoutParams(0, Ui.dp(context, 27), 1f));

        addView(head, Ui.lp(-1, Ui.dp(context, 32)));

        timelineHost = Ui.column(context);
        timelineHost.setPadding(Ui.dp(context, 7), 0, Ui.dp(context, 7), 0);
        addView(timelineHost, Ui.lp(-1, -2));

        detailWrap = Ui.column(context);
        detailWrap.setClipChildren(true);
        detailWrap.setPadding(Ui.dp(context, 12), Ui.dp(context, 9), Ui.dp(context, 12), Ui.dp(context, 10));
        detailWrap.setBackground(Ui.functionalGlass(24f, context));

        detailRowsHost = Ui.column(context);
        detailWrap.addView(detailRowsHost, Ui.lp(-1, -2));
        setDetailText(detailText, false);
        detailWrap.setVisibility(GONE);
        LinearLayout.LayoutParams dp = Ui.lp(-1, 0);
        dp.leftMargin = Ui.dp(context, 6);
        dp.rightMargin = Ui.dp(context, 6);
        dp.topMargin = Ui.dp(context, 3);
        addView(detailWrap, dp);

        // The status text itself is the disclosure target. No repeated chevrons.
        head.setClickable(true);
        head.setOnClickListener(v -> toggle());
        setOnClickListener(v -> toggle());
        applyState(state, summaryText);
    }

    public void update(State state, String titleText, String summaryText, String detailText) {
        if (detailText != null) setDetailText(detailText, expanded);
        applyState(state, summaryText);
    }

    /** One real tool start => one observable row; no model thought text is exposed. */
    public void startToolStep(String toolName, String label, String argsPreview) {
        AgentToolTimelineRow row = new AgentToolTimelineRow(getContext(), toolName, label, argsPreview);
        LinearLayout.LayoutParams lp = Ui.lp(-1, -2);
        lp.topMargin = Ui.dp(getContext(), 3);
        timelineHost.addView(row, lp);
        toolSteps.add(row);
        if (!SpringMotion.isReducedMotion()) {
            row.setAlpha(0f);
            row.setTranslationY(Ui.dp(getContext(), 7));
            row.animate().alpha(1f).translationY(0f).setDuration(250L)
                    .setInterpolator(ROW_OPEN).start();
        }
    }

    /** Finish the latest matching running row; same tool may be called more than once. */
    public boolean finishToolStep(String toolName, boolean success, String resultPreview) {
        for (int i = toolSteps.size() - 1; i >= 0; i--) {
            AgentToolTimelineRow step = toolSteps.get(i);
            if (!step.isFinished() && step.toolName().equals(toolName == null ? "" : toolName)) {
                step.finish(success, resultPreview);
                return true;
            }
        }
        return false;
    }

    public void endPendingTools() {
        for (AgentToolTimelineRow step : toolSteps) {
            if (!step.isFinished()) step.finishInterrupted();
        }
    }

    public void appendDetail(String more) {
        if (more == null || more.trim().isEmpty()) return;
        String current = String.join("\n", detailLines);
        setDetailText(current.isEmpty() ? more : current + "\n\n" + more, expanded);
    }

    public void setExpanded(boolean value) {
        if (expanded == value && (value == (detailWrap.getVisibility() == VISIBLE))) return;
        expanded = value;
        describe();
        animateDisclosure(value);
    }

    /**
     * FMV-DISCLOSURE-CASCADE-001.
     * Parent uses measured real height. Rows reveal top->bottom and collapse bottom->top with
     * capped stagger. Cancel/reverse starts from the currently presented height/properties.
     */
    private void animateDisclosure(boolean open) {
        final int generation = ++disclosureGeneration;
        if (disclosureAnimator != null) disclosureAnimator.cancel();
        cancelRowAnimations();
        if (detailRows.isEmpty()) {
            detailWrap.setVisibility(GONE);
            return;
        }

        if (SpringMotion.isReducedMotion()) {
            detailWrap.setVisibility(open ? VISIBLE : GONE);
            ViewGroup.LayoutParams lp = detailWrap.getLayoutParams();
            lp.height = open ? ViewGroup.LayoutParams.WRAP_CONTENT : 0;
            detailWrap.setLayoutParams(lp);
            setRowsResting(open);
            return;
        }

        final boolean wasVisible = detailWrap.getVisibility() == VISIBLE;
        final int start = wasVisible ? Math.max(0, detailWrap.getHeight()) : 0;
        int target;
        if (open) {
            detailWrap.setVisibility(VISIBLE);
            ViewGroup.LayoutParams natural = detailWrap.getLayoutParams();
            natural.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            detailWrap.setLayoutParams(natural);
            int available = Math.max(1, getWidth() - Ui.dp(getContext(), 12));
            int widthSpec = MeasureSpec.makeMeasureSpec(available, MeasureSpec.AT_MOST);
            detailWrap.measure(widthSpec, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            target = Math.max(Ui.dp(getContext(), 44), detailWrap.getMeasuredHeight());
        } else {
            target = 0;
        }

        ViewGroup.LayoutParams initial = detailWrap.getLayoutParams();
        initial.height = start;
        detailWrap.setLayoutParams(initial);

        if (open && start <= 1) initializeRowsCollapsed();
        animateRows(open);

        int count = detailRows.size();
        long duration = open
                ? Math.min(535L, 350L + Math.min(count, 7) * 24L)
                : Math.min(420L, 270L + Math.min(count, 7) * 18L);
        disclosureAnimator = ValueAnimator.ofInt(start, target);
        disclosureAnimator.setDuration(duration);
        disclosureAnimator.setInterpolator(open ? DRAWER_OPEN : DRAWER_CLOSE);
        disclosureAnimator.addUpdateListener(a -> {
            if (generation != disclosureGeneration) return;
            ViewGroup.LayoutParams lp = detailWrap.getLayoutParams();
            lp.height = (Integer) a.getAnimatedValue();
            detailWrap.setLayoutParams(lp);
        });
        disclosureAnimator.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled;
            @Override public void onAnimationCancel(Animator animation) { cancelled = true; }
            @Override public void onAnimationEnd(Animator animation) {
                if (cancelled || generation != disclosureGeneration) return;
                ViewGroup.LayoutParams lp = detailWrap.getLayoutParams();
                lp.height = open ? ViewGroup.LayoutParams.WRAP_CONTENT : 0;
                detailWrap.setLayoutParams(lp);
                if (!open) {
                    detailWrap.setVisibility(GONE);
                    // Keep the hidden rows in a readable resting state; next open initializes them.
                    setRowsResting(true);
                } else {
                    setRowsResting(true);
                }
            }
        });
        disclosureAnimator.start();
    }

    private void animateRows(boolean open) {
        int count = detailRows.size();
        if (count == 0) return;
        float maxStagger = open ? 180f : 120f;
        float cap = open ? 42f : 32f;
        float step = count > 1 ? Math.min(cap, maxStagger / (count - 1f)) : 0f;
        for (int visual = 0; visual < count; visual++) {
            int index = open ? visual : (count - 1 - visual);
            TextView row = detailRows.get(index);
            long delay = Math.round((open ? 58f : 0f) + visual * step);
            row.animate().cancel();
            row.setPivotX(row.getWidth() * .5f);
            row.setPivotY(0f);
            row.animate()
                    .alpha(open ? 1f : 0f)
                    .translationY(open ? 0f : -Ui.dp(getContext(), 9))
                    .scaleY(open ? 1f : .84f)
                    .setStartDelay(delay)
                    .setDuration(open ? 245L : 175L)
                    .setInterpolator(open ? ROW_OPEN : ROW_CLOSE)
                    .start();
        }
    }

    private void cancelRowAnimations() {
        for (TextView row : detailRows) row.animate().cancel();
    }

    private void initializeRowsCollapsed() {
        for (TextView row : detailRows) {
            row.animate().cancel();
            row.setAlpha(0f);
            row.setTranslationY(-Ui.dp(getContext(), 9));
            row.setScaleY(.82f);
            row.setPivotY(0f);
        }
    }

    private void setRowsResting(boolean visible) {
        for (TextView row : detailRows) {
            row.animate().cancel();
            row.setAlpha(visible ? 1f : 0f);
            row.setTranslationY(0f);
            row.setScaleY(1f);
            row.setPivotY(0f);
        }
    }

    private void setDetailText(String value, boolean animateNewRows) {
        String safe = value == null ? "" : value.replace("\r\n", "\n");
        String[] raw = safe.split("\n", -1);
        ArrayList<String> next = new ArrayList<>();
        for (String line : raw) {
            String cleaned = line == null ? "" : line.replace('\t', ' ').trim();
            if (!cleaned.isEmpty()) next.add(cleaned);
        }

        int common = 0;
        while (common < detailLines.size() && common < next.size()
                && detailLines.get(common).equals(next.get(common))) common++;
        while (detailRows.size() > common) {
            TextView removed = detailRows.remove(detailRows.size() - 1);
            detailRowsHost.removeView(removed);
        }
        while (detailLines.size() > common) detailLines.remove(detailLines.size() - 1);

        final int oldCount = detailRows.size();
        for (int i = common; i < next.size(); i++) {
            String line = next.get(i);
            detailLines.add(line);
            TextView row = Ui.text(getContext(), line, 9.8f, Ui.TEXT_2, false);
            row.setTypeface(Typeface.create("monospace", Typeface.NORMAL));
            row.setTextIsSelectable(true);
            row.setLineSpacing(Ui.dp(getContext(), 1), 1f);
            LinearLayout.LayoutParams rp = Ui.lp(-1, -2);
            if (i > 0) rp.topMargin = Ui.dp(getContext(), 4);
            detailRowsHost.addView(row, rp);
            detailRows.add(row);
        }

        if (expanded && animateNewRows && detailRows.size() > oldCount && !SpringMotion.isReducedMotion()) {
            int added = detailRows.size() - oldCount;
            float step = added > 1 ? Math.min(42f, 180f / (added - 1f)) : 0f;
            for (int i = oldCount; i < detailRows.size(); i++) {
                TextView row = detailRows.get(i);
                int visual = i - oldCount;
                row.setAlpha(0f);
                row.setTranslationY(-Ui.dp(getContext(), 9));
                row.setScaleY(.82f);
                row.setPivotY(0f);
                row.animate().alpha(1f).translationY(0f).scaleY(1f)
                        .setStartDelay(Math.round(visual * step))
                        .setDuration(245L).setInterpolator(ROW_OPEN).start();
            }
        }
    }

    private void toggle() { setExpanded(!expanded); }

    private void applyState(State state, String summaryText) {
        if (state == null) state = State.INFO;
        String label = summaryText == null || summaryText.trim().isEmpty()
                ? (state == State.RUNNING ? "正在处理" : state == State.DONE ? "完成" : state == State.FAILED ? "执行失败" : "处理过程")
                : summaryText.trim();
        if (state == State.RUNNING) {
            if (lattice.state() == LatticeLoaderView.State.WORKING) lattice.updateWorkingLabel(label); else lattice.setWorking(label);
        } else if (state == State.DONE) lattice.setDone(label);
        else if (state == State.FAILED) lattice.setError(label);
        else lattice.setIdle(label);
        currentLabel = label;
        describe();
    }

    private void describe() {
        setContentDescription(currentLabel + (expanded ? "，已展开，点击收起" : "，点击展开详情"));
    }
}
