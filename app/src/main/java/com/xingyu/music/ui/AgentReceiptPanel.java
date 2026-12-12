package com.xingyu.music.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;

/** Compact, inspectable goals. One per multi-step turn; never an executable model card. */
final class AgentReceiptPanel extends LinearLayout {
    private final AgentWorkReceipt receipt;
    private final LinearLayout heading, body;
    private final TextView title, count, disclosure, copy;
    private final Rail rail;
    private final ArrayList<LinearLayout> rows = new ArrayList<>();
    private boolean open;
    private String terminal;
    private ValueAnimator reveal;
    private int generation;

    AgentReceiptPanel(Context c, AgentWorkReceipt receipt) {
        super(c);
        this.receipt = receipt;
        setOrientation(VERTICAL);
        setPadding(Ui.dp(c, 12), 0, Ui.dp(c, 12), Ui.dp(c, 10));
        setBackground(Ui.tintedGlass(Ui.CYAN, 16, c));

        heading = Ui.row(c);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        heading.setMinimumHeight(Ui.dp(c, 44));
        heading.setFocusable(true);
        heading.setFocusableInTouchMode(false);
        title = Ui.text(c, "任务进度", 13f, Ui.TEXT, true);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        count = Ui.text(c, "", 11.5f, Ui.TEXT_2, false);
        disclosure = Ui.text(c, "展开", 12f, Ui.CYAN, true);
        disclosure.setPadding(Ui.dp(c, 12), 0, 0, 0);
        heading.addView(title, new LayoutParams(0, -2, 1));
        heading.addView(count, Ui.lp(-2, -2));
        heading.addView(disclosure, Ui.lp(-2, -2));
        heading.setOnClickListener(v -> toggle());
        addView(heading, Ui.lp(-1, -2));

        rail = new Rail(c);
        rail.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        addView(rail, Ui.lp(-1, Ui.dp(c, 3)));
        body = Ui.column(c);
        body.setVisibility(GONE);
        body.setPadding(0, Ui.dp(c, 5), 0, 0);
        copy = Ui.text(c, "复制摘要", 12f, Ui.CYAN, true);
        copy.setContentDescription("复制本轮回执摘要");
        copy.setGravity(Gravity.CENTER);
        copy.setPadding(Ui.dp(c, 10), 0, Ui.dp(c, 10), 0);
        copy.setFocusable(true);
        copy.setFocusableInTouchMode(false);
        Ui.applyRipple(copy, 0x3375aadf);
        copy.setOnClickListener(v -> copyReceipt());
        LayoutParams cp = Ui.lp(-2, Ui.dp(c, 44));
        cp.gravity = Gravity.END;
        body.addView(copy, cp);
        addView(body, Ui.lp(-1, -2));
    }

    void render(String finalLabel) {
        terminal = finalLabel;
        title.setText(terminal == null ? "任务进度" : "本轮回执");
        count.setText(receipt.countLabel());
        describe();
        rail.refresh();
        if (open) bindRows();
    }

    private void describe() {
        disclosure.setText(open ? "收起" : "展开");
        heading.setContentDescription(title.getText() + "，" + receipt.countLabel() + (open ? "，收起" : "，展开"));
    }

    private int tint(String state) {
        return switch (state) {
            case "verified" -> Ui.GREEN;
            case "failed", "error" -> Ui.RED;
            case "pending" -> terminal == null ? Ui.TEXT_2 : Ui.GOLD;
            case "running", "in_progress" -> terminal == null ? Ui.CYAN : Ui.GOLD;
            default -> Ui.GOLD;
        };
    }

    /** Detail views are allocated only for a user-opened panel. They are never
     * built from the tool transcript and never own a runnable or a task key. */
    private void bindRows() {
        int size = receipt.steps().size();
        while (rows.size() > size) body.removeView(rows.remove(rows.size() - 1));
        for (int i = 0; i < size; i++) {
            if (i >= rows.size()) {
                LinearLayout line = Ui.row(getContext());
                line.setMinimumHeight(Ui.dp(getContext(), 30));
                line.setGravity(Gravity.CENTER_VERTICAL);
                TextView name = Ui.text(getContext(), "", 12.5f, Ui.TEXT, false);
                TextView status = Ui.text(getContext(), "", 11.5f, Ui.TEXT_2, false);
                line.addView(name, new LayoutParams(0, -2, 1));
                line.addView(status, Ui.lp(-2, -2));
                body.addView(line, i, Ui.lp(-1, -2));
                rows.add(line);
            }
            AgentWorkReceipt.Step step = receipt.steps().get(i);
            LinearLayout line = rows.get(i);
            TextView name = (TextView) line.getChildAt(0), status = (TextView) line.getChildAt(1);
            String state = step.description(terminal != null);
            if (!step.label.contentEquals(name.getText())) name.setText(step.label);
            if (!state.contentEquals(status.getText())) status.setText(state);
            status.setTextColor(tint(step.state));
            line.setContentDescription(step.label + "，" + state);
        }
    }

    private void copyReceipt() {
        StringBuilder text = new StringBuilder("Lunaxy · ").append(terminal == null ? "执行中" : terminal)
                .append(" · ").append(receipt.countLabel());
        for (AgentWorkReceipt.Step step : receipt.steps())
            text.append('\n').append(step.label).append("：").append(step.description(terminal != null));
        ClipboardManager cm = getContext().getSystemService(ClipboardManager.class);
        try {
            if (cm == null) throw new IllegalStateException();
            cm.setPrimaryClip(ClipData.newPlainText("Lunaxy 回执", text));
            if (android.os.Build.VERSION.SDK_INT < 33)
                Toast.makeText(getContext(), "已复制回执摘要", Toast.LENGTH_SHORT).show();
        } catch (RuntimeException denied) {
            Toast.makeText(getContext(), "复制失败", Toast.LENGTH_SHORT).show();
        }
    }

    private void toggle() {
        open = !open;
        describe();
        int id = ++generation;
        if (reveal != null) reveal.cancel();
        if (open) bindRows();
        boolean wasVisible = body.getVisibility() == VISIBLE;
        int from = wasVisible ? body.getHeight() : 0;
        int width = getWidth() - getPaddingLeft() - getPaddingRight();
        if (SpringMotion.isReducedMotion() || width <= 0 || !isAttachedToWindow()) {
            settle(); return;
        }
        body.setVisibility(VISIBLE);
        body.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        int natural = body.getMeasuredHeight();
        int to = open ? natural : 0;
        if (from == to) { settle(); return; }
        int count = rows.size();
        for (int i = 0; i < count; i++) {
            View row = rows.get(i);
            row.animate().cancel();
            if (!wasVisible) { row.setAlpha(0f); row.setTranslationY(-Ui.dp(getContext(), 5)); }
            int rank = open ? i : count - i - 1;
            row.animate().alpha(open ? 1f : 0f).translationY(open ? 0 : -Ui.dp(getContext(), 5))
                    .setStartDelay(Math.min(105L, rank * 23L)).setDuration(open ? 170 : 110)
                    .setInterpolator(SpringMotion.SOFT).start();
        }
        body.getLayoutParams().height = from;
        body.requestLayout();
        reveal = ValueAnimator.ofInt(from, to);
        reveal.setDuration(open ? 300 : 215);
        reveal.setInterpolator(SpringMotion.SOFT);
        reveal.addUpdateListener(a -> {
            if (id != generation) return;
            body.getLayoutParams().height = (Integer) a.getAnimatedValue();
            body.requestLayout();
        });
        reveal.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator a) {
                if (id == generation) settle();
            }
        });
        reveal.start();
    }

    private void settle() {
        reveal = null;
        body.setVisibility(open ? VISIBLE : GONE);
        body.getLayoutParams().height = LayoutParams.WRAP_CONTENT;
        body.requestLayout();
        for (View row : rows) {
            row.animate().cancel();
            row.setTranslationY(0f);
            row.setAlpha(1f);
        }
    }

    @Override protected void onDetachedFromWindow() {
        generation++;
        if (reveal != null) { reveal.cancel(); settle(); }
        super.onDetachedFromWindow();
    }

    /** A segment belongs to a named native goal, not to a model round or a timeout. */
    private final class Rail extends View {
        private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final ArrayList<String> known = new ArrayList<>();
        private ValueAnimator motion;
        private float fraction = 1f;
        private final ArrayList<Integer> fresh = new ArrayList<>();
        Rail(Context context) { super(context); }

        void refresh() {
            if (receipt.steps().isEmpty()) return;
            boolean changed = known.size() != receipt.steps().size();
            for (int i = 0; i < known.size() && !changed; i++)
                changed = !known.get(i).equals(receipt.steps().get(i).state);
            if (!changed) { invalidate(); return; }
            if (motion != null) motion.cancel();
            fresh.clear();
            for (int i = 0; i < receipt.steps().size(); i++) {
                String state = receipt.steps().get(i).state;
                if ("verified".equals(state) && (i >= known.size() || !state.equals(known.get(i)))) fresh.add(i);
            }
            known.clear();
            for (AgentWorkReceipt.Step step : receipt.steps()) known.add(step.state);
            fraction = 1f;
            if (!fresh.isEmpty() && isAttachedToWindow() && !SpringMotion.isReducedMotion()) {
                motion = ValueAnimator.ofFloat(0, 1);
                motion.setInterpolator(SpringMotion.SOFT);
                motion.setDuration(245);
                motion.addUpdateListener(a -> { fraction = (float) a.getAnimatedValue(); invalidate(); });
                motion.start();
            }
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            int n = receipt.steps().size();
            if (n == 0) return;
            float gap = Math.min(Ui.dp(getContext(), 4), getWidth() / (2f * n));
            float width = (getWidth() - (n - 1) * gap) / n, r = getHeight() * .5f;
            for (int i = 0; i < n; i++) {
                float left = i * (width + gap);
                String state = receipt.steps().get(i).state;
                ink.setColor(Ui.withAlpha(Ui.TEXT_2, 45));
                canvas.drawRoundRect(left, 0, left + width, getHeight(), r, r, ink);
                if ("pending".equals(state) && terminal == null) continue;
                ink.setColor(tint(state));
                float scale = fresh.contains(i) ? fraction : 1f;
                canvas.drawRoundRect(left, 0, left + width * scale, getHeight(), r, r, ink);
            }
        }

        @Override protected void onDetachedFromWindow() {
            if (motion != null) motion.cancel();
            fraction = 1f;
            super.onDetachedFromWindow();
        }
    }
}
