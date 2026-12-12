package com.xingyu.music.agent;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.xingyu.music.ui.AgentOrbView;
import com.xingyu.music.ui.AgentPanel;
import com.xingyu.music.ui.AgentWorkReceipt;
import com.xingyu.music.ui.AgentToolTimelineRow;
import com.xingyu.music.ui.LatticeLoaderView;
import com.xingyu.music.ui.SpringMotion;

/**
 * V139: opt-in system overlay for wake-initiated turns, not an Activity takeover.
 * Reuses the actual Agent thinking and tool-timeline views. No audio source or model is owned here.
 * Every status is produced by recognizer/runtime callbacks; no synthetic tool steps.
 */
public final class GlobalWakeCard {
    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final WindowManager windows;
    private final int maxHeight;
    private final int scrollHeight;
    /** Measure the complete card, not just its scrollable contents, against the viewport cap. */
    private final class HeightCappedCard extends LinearLayout {
        HeightCappedCard(Context context) { super(context); }
        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            super.onMeasure(widthSpec, View.MeasureSpec.makeMeasureSpec(maxHeight, View.MeasureSpec.AT_MOST));
        }
    }
    private LinearLayout root;
    private ScrollView scroller;
    private final class BoundedScrollView extends ScrollView {
        BoundedScrollView(Context context) { super(context); }
        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            super.onMeasure(widthSpec, View.MeasureSpec.makeMeasureSpec(scrollHeight, View.MeasureSpec.AT_MOST));
        }
    }
    private LinearLayout timeline;
    private TextView status;
    private AgentOrbView orb;
    private LatticeLoaderView loader;
    private Runnable onClose;
    private Runnable dismissTask;
    private boolean attached;
    private AgentWorkReceipt receipt = new AgentWorkReceipt();
    private String outcome = "";
    private int generation;

    public GlobalWakeCard(Context ctx, Runnable onClose) {
        context = ctx.getApplicationContext();
        windows = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
        this.onClose = onClose;
        float density = context.getResources().getDisplayMetrics().density;
        int screenH = context.getResources().getDisplayMetrics().heightPixels;
        maxHeight = Math.max(1, screenH / 3 - (int) (12 * density));
        scrollHeight = Math.max(1, maxHeight - (int) (121 * density));
    }

    private int dp(float v) { return Math.round(v * context.getResources().getDisplayMetrics().density); }
    private GradientDrawable background(int color, int stroke) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(22));
        d.setStroke(dp(1), stroke);
        return d;
    }
    private TextView text(String value, int size, int color, boolean bold) {
        TextView t = new TextView(context);
        t.setText(value);
        t.setTextColor(color);
        t.setTextSize(size);
        if (bold) t.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
        t.setIncludeFontPadding(false);
        return t;
    }
    private void post(Runnable run) { if (Looper.myLooper() == Looper.getMainLooper()) run.run(); else main.post(run); }

    public boolean show() {
        if (!Settings.canDrawOverlays(context) || windows == null) return false;
        if (Looper.myLooper() != Looper.getMainLooper()) return false;
        {
            cancelDismiss();
            if (attached) removeWindow();
            receipt = new AgentWorkReceipt();
            outcome = "";
            generation++;
            root = new HeightCappedCard(context);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setPadding(dp(14), dp(10), dp(14), dp(12));
            root.setBackground(background(Color.argb(246, 10, 15, 30), Color.argb(95, 148, 176, 245)));
            root.setElevation(dp(18));
            root.setClipToOutline(true);

            LinearLayout header = new LinearLayout(context);
            header.setGravity(Gravity.CENTER_VERTICAL);
            orb = new AgentOrbView(context);
            orb.setPhase(AgentOrbView.Phase.LISTENING);
            header.addView(orb, new LinearLayout.LayoutParams(dp(42), dp(42)));
            LinearLayout names = new LinearLayout(context);
            names.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(0, -2, 1);
            np.leftMargin = dp(8);
            header.addView(names, np);
            names.addView(text("Lunaxy · 星光唤醒", 15, Color.WHITE, true));
            status = text("正在准备麦克风…", 11, Color.rgb(184, 202, 237), false);
            status.setSingleLine(true);
            status.setEllipsize(android.text.TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, -2);
            sp.topMargin = dp(5);
            names.addView(status, sp);
            TextView close = text("×", 28, Color.rgb(226, 234, 255), false);
            close.setGravity(Gravity.CENTER);
            close.setContentDescription("关闭并终止本次语音指令");
            close.setBackground(background(Color.argb(35, 255, 255, 255), Color.argb(40, 255, 255, 255)));
            header.addView(close, new LinearLayout.LayoutParams(dp(42), dp(42)));
            close.setOnClickListener(v -> { if (this.onClose != null) this.onClose.run(); });
            root.addView(header, new LinearLayout.LayoutParams(-1, dp(45)));

            loader = new LatticeLoaderView(context);
            loader.setWorking("正在聆听");
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(26));
            lp.topMargin = dp(6);
            root.addView(loader, lp);

            scroller = new BoundedScrollView(context);
            scroller.setVerticalScrollBarEnabled(false);
            scroller.setFillViewport(false);
            timeline = new LinearLayout(context);
            timeline.setOrientation(LinearLayout.VERTICAL);
            timeline.setPadding(dp(2), dp(3), dp(2), dp(4));
            scroller.addView(timeline, new ScrollView.LayoutParams(-1, -2));
            LinearLayout.LayoutParams ss = new LinearLayout.LayoutParams(-1, -2);
            ss.topMargin = dp(6);
            root.addView(scroller, ss);

            WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                    Math.max(dp(240), context.getResources().getDisplayMetrics().widthPixels - dp(24)),
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                    android.graphics.PixelFormat.TRANSLUCENT);
            params.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            params.y = dp(55);
            params.setTitle("Lunaxy Agent Voice Card");
            try {
                windows.addView(root, params);
                attached = true;
                root.setAlpha(0f);
                root.setTranslationY(-dp(18));
                root.animate().alpha(1f).translationY(0f).setDuration(SpringMotion.isReducedMotion() ? 0 : 280).start();
                addText("说出你的指令，我会接着处理", false);
            } catch (RuntimeException e) { attached = false; root = null; }
        }
        return attached;
    }

    private void cancelDismiss() {
        if (dismissTask != null) main.removeCallbacks(dismissTask);
        dismissTask = null;
    }
    private void removeWindow() {
        if (!attached) return;
        attached = false;
        try { if (root != null) windows.removeViewImmediate(root); } catch (RuntimeException ignored) { }
        root = null;
        timeline = null;
        scroller = null;
    }
    public void hideNow() { post(() -> { generation++; cancelDismiss(); removeWindow(); }); }
    public void finishAfterDelay(long delayMs) {
        post(() -> {
            if (!attached) return;
            cancelDismiss();
            final int id = ++generation;
            dismissTask = () -> {
                if (!attached || id != generation || root == null) return;
                if (SpringMotion.isReducedMotion()) { removeWindow(); return; }
                root.animate().alpha(0f).translationY(-dp(12)).setDuration(320L)
                        .withEndAction(() -> { if (id == generation) removeWindow(); }).start();
            };
            main.postDelayed(dismissTask, delayMs);
        });
    }
    public void listening(String description) { post(() -> { if (status != null) status.setText(description); if (orb != null) orb.setPhase(AgentOrbView.Phase.LISTENING); }); }
    public void level(float value) { post(() -> { if (orb != null) orb.setInputLevel(value); }); }
    public void partial(String value) { post(() -> { if (status != null && value != null && !value.trim().isEmpty()) status.setText("听到：" + value.trim()); }); }
    public void recognized(String command) { post(() -> {
        if (!attached) return;
        orb.setPhase(AgentOrbView.Phase.THINKING);
        status.setText("已识别 · 正在执行");
        loader.setWorking("Agent 正在思考");
        addText("你：" + command, true);
    }); }
    public void state(String description) { post(() -> {
        if (!attached) return;
        status.setText(description == null ? "正在处理" : description);
        if (orb != null) orb.setPhase(AgentOrbView.Phase.THINKING);
        if (loader != null) loader.updateWorkingLabel(description);
    }); }
    /** Only real Agent trace callbacks create timeline messages. No invented thinking steps. */
    public void trace(String title, String summary, boolean done) { post(() -> {
        if (!attached) return;
        String headline = title == null ? "思考过程" : title.trim();
        String content = summary == null ? "" : summary.trim();
        if (!content.isEmpty()) addText("· " + headline + " · " + content, false);
    }); }
    public void toolStart(String name, String args) { post(() -> {
        if (!attached) return;
        orb.setPhase(AgentOrbView.Phase.TOOL);
        String label = AgentPanel.toolDisplayName(name, args);
        status.setText("正在执行工具 · " + label);
        receipt.beginTool();
        AgentToolTimelineRow row = new AgentToolTimelineRow(context, name, label, args);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(5);
        timeline.addView(row, p);
        trimTimeline();
        scrollToLatest();
    }); }
    public void toolResult(String name, boolean success, String output) { post(() -> {
        if (!attached) return;
        for (int i = timeline.getChildCount() - 1; i >= 0; i--) {
            View item = timeline.getChildAt(i);
            if (item instanceof AgentToolTimelineRow) {
                AgentToolTimelineRow row = (AgentToolTimelineRow) item;
                if (!row.isFinished() && row.toolName().equals(name)) {
                    row.finish(success, output);
                    receipt.toolResult(name, success, output);
                    break;
                }
            }
        }
        scrollToLatest();
    }); }
    public void taskProgress(String stepsJson) { post(() -> {
        if (attached) receipt.progress(stepsJson);
    }); }

    public void taskOutcome(String terminal) { post(() -> {
        if (attached) outcome = terminal;
    }); }

    private void endPendingTools() {
        if (timeline == null) return;
        for (int i = 0; i < timeline.getChildCount(); i++) {
            if (timeline.getChildAt(i) instanceof AgentToolTimelineRow row && !row.isFinished())
                row.finishInterrupted();
        }
    }

    public void result(String result) { post(() -> {
        if (!attached) return;
        endPendingTools();
        AgentWorkReceipt.Result resolved = receipt.resolve(outcome, false);
        switch (resolved.tone) {
            case VERIFIED -> loader.setDone(resolved.label);
            case FAILED -> loader.setError(resolved.label);
            default -> loader.setIdle(resolved.label);
        }
        orb.setPhase(resolved.tone == AgentWorkReceipt.Tone.FAILED ? AgentOrbView.Phase.ERROR : AgentOrbView.Phase.IDLE);
        status.setText(resolved.label);
        if (result != null && !result.trim().isEmpty()) addText(result, false);
    }); }
    public void error(String error) { post(() -> {
        if (!attached) return;
        endPendingTools();
        loader.setError("失败 · 可再次唤醒");
        orb.setPhase(AgentOrbView.Phase.ERROR);
        status.setText("此轮未完成");
        addText(error, false);
    }); }
    private void addText(String body, boolean highlighted) {
        if (!attached || timeline == null || body == null) return;
        TextView line = text(body.length() > 1100 ? body.substring(0, 1100) + "…" : body,
                highlighted ? 13 : 12, highlighted ? Color.WHITE : Color.rgb(211, 225, 247), highlighted);
        line.setLineSpacing(dp(2), 1.08f);
        line.setPadding(dp(7), dp(7), dp(7), dp(7));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(3);
        timeline.addView(line, p);
        trimTimeline();
        scrollToLatest();
    }
    /** Bound history memory during long tool runs; keep the latest actionable rows visible. */
    private void trimTimeline() {
        if (timeline == null) return;
        while (timeline.getChildCount() > 48) timeline.removeViewAt(0);
    }
    private void scrollToLatest() { if (scroller != null) scroller.post(() -> { if (scroller != null) scroller.fullScroll(View.FOCUS_DOWN); }); }
}
