package com.xingyu.music.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Real (not inferred) Agent tool-call timeline entry. One entry per onToolStart event.
 * Collapsed row remains visible; its own 180-degree disclosure exposes a sanitized
 * tool name, actual argument preview, actual result preview, and measured duration.
 * Never display hidden chain-of-thought, HTTP credentials or full network payloads.
 */
public final class AgentToolTimelineRow extends LinearLayout {
    private static final android.view.animation.Interpolator OPEN = new PathInterpolator(.18f, .80f, .22f, 1f);
    private static final android.view.animation.Interpolator CLOSE = new PathInterpolator(.30f, .04f, .70f, .35f);
    private static final Pattern CREDENTIALS = Pattern.compile(
            "(?i)(\\\"(?:api_?key|access_?token|refresh_?token|authorization|password|secret|cookie|client_?secret)\\\"\\s*:\\s*\\\")[^\\\"]*(\\\")");
    private static final Pattern BEARER = Pattern.compile("(?i)Bearer\\s+[A-Za-z0-9._~+/=-]{10,}");

    private final String name;
    private final long startedAt = SystemClock.elapsedRealtime();
    private final AgentStatusMorphView statusIcon;
    private final TextView statusLabel;
    private final TextView durationLabel;
    private final LinearLayout head, details;
    private final ArrayList<TextView> codeRows = new ArrayList<>();
    private final String args;
    private String result = "执行中，等待工具返回…";
    private boolean expanded;
    private boolean finished;
    private ValueAnimator heightAnimation;
    private int generation;

    public AgentToolTimelineRow(Context context, String toolName, String friendlyName, String argsPreview) {
        super(context);
        name = toolName == null ? "" : toolName;
        args = scrub(argsPreview, 620);
        setOrientation(VERTICAL);
        setPadding(Ui.dp(context, 6), 0, Ui.dp(context, 6), 0);

        head = Ui.row(context);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Ui.dp(context, 2), Ui.dp(context, 4), 0, Ui.dp(context, 4));
        AgentSemanticGlyph semantic=new AgentSemanticGlyph(context,name);
        head.addView(semantic,Ui.lp(Ui.dp(context,16),Ui.dp(context,23)));
        statusIcon = new AgentStatusMorphView(context);
        head.addView(statusIcon, Ui.lp(Ui.dp(context, 14), Ui.dp(context, 23)));
        statusLabel = Ui.text(context, friendlyName == null ? name : friendlyName, 11.4f, Ui.TEXT, false);
        statusLabel.setSingleLine(true);
        statusLabel.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(0, Ui.dp(context, 23), 1f);
        statusLabel.setGravity(Gravity.CENTER_VERTICAL);
        labelLp.leftMargin = Ui.dp(context, 4);
        head.addView(statusLabel, labelLp);
        durationLabel = Ui.text(context, "运行中", 9.5f, Ui.TEXT_2, false);
        durationLabel.setGravity(Gravity.CENTER);
        head.addView(durationLabel, Ui.lp(Ui.dp(context, 92), Ui.dp(context, 23)));
        addView(head, Ui.lp(-1, Ui.dp(context, 31)));

        details = Ui.column(context);
        details.setPadding(Ui.dp(context, 14), Ui.dp(context, 6), Ui.dp(context, 7), Ui.dp(context, 9));
        details.setBackground(Ui.contentSurface(14, context));
        addCodeRow("调用工具", name);
        addCodeRow("工具层入口", "AgentToolRegistry.execute(\"" + name + "\", args)");
        addCodeRow("调用参数", args.isEmpty() ? "{}" : args);
        addCodeRow("返回结果", result);
        details.setVisibility(GONE);
        LinearLayout.LayoutParams bodyLp = Ui.lp(-1, 0);
        bodyLp.bottomMargin = Ui.dp(context, 4);
        addView(details, bodyLp);

        head.setClickable(true);
        describe();
        head.setOnClickListener(v -> setExpanded(!expanded));
    }

    private void addCodeRow(String key, String value) {
        TextView text = Ui.text(getContext(), key + "\n" + value, 9.4f, Ui.TEXT_2, false);
        text.setTypeface(Typeface.create("monospace", Typeface.NORMAL));
        text.setTextIsSelectable(true);
        text.setLineSpacing(Ui.dp(getContext(), 2), 1f);
        LinearLayout.LayoutParams lp = Ui.lp(-1, -2);
        if (!codeRows.isEmpty()) lp.topMargin = Ui.dp(getContext(), 8);
        details.addView(text, lp);
        codeRows.add(text);
    }

    public String toolName() { return name; }
    public boolean isFinished() { return finished; }

    public void finish(boolean success, String resultPreview) {
        settle(AgentToolOutcome.fromReceipt(success, resultPreview), resultPreview);
    }

    public void finishInterrupted() {
        settle(AgentToolOutcome.UNVERIFIED, "未收到工具结果，无法核验");
    }

    private void settle(AgentToolOutcome state, String resultPreview) {
        if (finished) return;
        finished = true;
        statusIcon.finish(state);
        long duration = Math.max(0L, SystemClock.elapsedRealtime() - startedAt);
        durationLabel.setText(String.format(Locale.ROOT, "%s · %.1fs", state.label, duration / 1000f));
        result = scrub(resultPreview, 950);
        if (result.isEmpty()) result = state.label + "（无附加输出）";
        codeRows.get(3).setText("返回结果\n" + result);
        describe();
        if (expanded) details.requestLayout();
    }

    private void describe() {
        head.setContentDescription("工具 " + statusLabel.getText() + "，" + durationLabel.getText()
                + (expanded ? "，点击收起" : "，点击展开详情"));
    }

    private static String scrub(String text, int limit) {
        if (text == null) return "";
        String safe = CREDENTIALS.matcher(text).replaceAll("$1••••$2");
        safe = BEARER.matcher(safe).replaceAll("Bearer ••••");
        safe = safe.replace("\\r", "");
        return safe.length() <= limit ? safe : safe.substring(0, limit) + "…";
    }

    public void setExpanded(boolean open) {
        if (expanded == open) return;
        expanded = open;
        describe();
        if (SpringMotion.isReducedMotion()) {
            details.setVisibility(open ? VISIBLE : GONE);
            ViewGroup.LayoutParams lp = details.getLayoutParams();
            lp.height = open ? ViewGroup.LayoutParams.WRAP_CONTENT : 0;
            details.setLayoutParams(lp);
            return;
        }
        final int id = ++generation;
        if (heightAnimation != null) heightAnimation.cancel();
        for (TextView text : codeRows) text.animate().cancel();
        int from = details.getVisibility() == VISIBLE ? Math.max(0, details.getHeight()) : 0;
        int to = 0;
        if (open) {
            details.setVisibility(VISIBLE);
            ViewGroup.LayoutParams measuring = details.getLayoutParams();
            measuring.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            details.setLayoutParams(measuring);
            int available = Math.max(1, getWidth() - Ui.dp(getContext(), 14));
            details.measure(MeasureSpec.makeMeasureSpec(available, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            to = Math.max(Ui.dp(getContext(), 44), details.getMeasuredHeight());
        }
        ViewGroup.LayoutParams initial = details.getLayoutParams();
        initial.height = from;
        details.setLayoutParams(initial);
        for (int i = 0; i < codeRows.size(); i++) {
            TextView row = codeRows.get(i);
            if (open && from == 0) { row.setAlpha(0f); row.setTranslationY(-Ui.dp(getContext(), 7)); }
            row.animate().alpha(open ? 1f : 0f)
                    .translationY(open ? 0f : -Ui.dp(getContext(), 7))
                    .setStartDelay((open ? i : codeRows.size() - i - 1) * 36L)
                    .setDuration(open ? 240L : 150L)
                    .setInterpolator(open ? OPEN : CLOSE).start();
        }
        heightAnimation = ValueAnimator.ofInt(from, to);
        heightAnimation.setDuration(open ? 340L : 245L);
        heightAnimation.setInterpolator(open ? OPEN : CLOSE);
        heightAnimation.addUpdateListener(a -> {
            if (generation != id) return;
            ViewGroup.LayoutParams lp = details.getLayoutParams();
            lp.height = (Integer) a.getAnimatedValue();
            details.setLayoutParams(lp);
        });
        heightAnimation.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled;
            @Override public void onAnimationCancel(Animator a) { cancelled = true; }
            @Override public void onAnimationEnd(Animator a) {
                if (cancelled || generation != id) return;
                ViewGroup.LayoutParams lp = details.getLayoutParams();
                lp.height = open ? ViewGroup.LayoutParams.WRAP_CONTENT : 0;
                details.setLayoutParams(lp);
                if (!open) details.setVisibility(GONE);
            }
        });
        heightAnimation.start();
    }
}
