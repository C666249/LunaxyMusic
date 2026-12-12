package com.xingyu.music.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/**
 * Native Android port of the supplied LatticeLoader motion.
 *
 * R9 keeps this strictly presentation-only. While work is running the 3x3 lattice follows the
 * supplied orbit timing. On completion every cell settles into green with a short stagger rather
 * than morphing into a check glyph; error settles the whole lattice into red. No model/tool call is
 * created by this view.
 */
public final class LatticeLoaderView extends LinearLayout {
    public enum State { IDLE, WORKING, DONE, ERROR }

    private static final int[] ORBIT = {0, 1, 2, 7, -1, 3, 6, 5, 4};
    private static final long STEP_MS = 108L;
    private static final long CYCLE_MS = 864L;
    private static final long SETTLE_STAGGER_MS = 34L;
    private static final long SETTLE_CELL_MS = 360L;

    private final Grid grid;
    private final TextView label;
    private String targetLabel = "";
    private final TextView timer;
    private State state = State.IDLE;
    private long startedAt;
    private long settledAt;
    private int accent = Ui.mix(Ui.CYAN, Ui.PURPLE, .42f);

    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            if (state != State.WORKING) return;
            updateTimer();
            grid.invalidate();
            postDelayed(this, 100L);
        }
    };

    public LatticeLoaderView(Context context) {
        super(context);
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setFocusable(true);
        setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);

        grid = new Grid(context);
        addView(grid, new LinearLayout.LayoutParams(Ui.dp(context, 19), Ui.dp(context, 23)));

        label = Ui.text(context, "准备好了", 11.5f, Ui.TEXT_2, false);
        label.setGravity(Gravity.CENTER_VERTICAL);
        label.setSingleLine(true);
        label.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(context, 23), 1f);
        lp.leftMargin = Ui.dp(context, 5);
        addView(label, lp);

        timer = Ui.text(context, "", 10.2f, Ui.DIM, false);
        timer.setGravity(Gravity.CENTER_VERTICAL | Gravity.RIGHT);
        timer.setTypeface(android.graphics.Typeface.create("monospace", android.graphics.Typeface.NORMAL));
        addView(timer, new LinearLayout.LayoutParams(Ui.dp(context, 52), Ui.dp(context, 23)));
        setIdle("准备好了");
    }

    public void setAccent(int color) { accent = color; grid.invalidate(); }

    public void setWorking(String text) {
        state = State.WORKING;
        startedAt = SystemClock.elapsedRealtime();
        settledAt = 0L;
        transitionLabel(clean(text, "Thinking"));
        removeCallbacks(ticker);
        updateTimer();
        ticker.run();
        updateA11y();
    }

    public void updateWorkingLabel(String text) {
        if (state != State.WORKING) { setWorking(text); return; }
        transitionLabel(clean(text, "正在处理"));
        updateA11y();
    }

    public void setDone(String text) { finish(State.DONE, clean(text, "完成")); }
    public void setError(String text) { finish(State.ERROR, clean(text, "失败")); }

    public void setIdle(String text) {
        removeCallbacks(ticker);
        state = State.IDLE;
        startedAt = 0L;
        settledAt = 0L;
        timer.setText("");
        transitionLabel(clean(text, "准备好了"));
        grid.invalidate();
        updateA11y();
    }

    public State state() { return state; }

    private void finish(State target, String text) {
        long elapsed = startedAt <= 0L ? 0L : Math.max(0L, SystemClock.elapsedRealtime() - startedAt);
        removeCallbacks(ticker);
        state = target;
        settledAt = SystemClock.elapsedRealtime();
        transitionLabel(text);
        timer.setText(formatElapsed(elapsed));
        grid.invalidate();
        updateA11y();
    }

    private void updateTimer() {
        long elapsed = startedAt <= 0L ? 0L : Math.max(0L, SystemClock.elapsedRealtime() - startedAt);
        timer.setText(formatElapsed(elapsed));
    }

    private static String formatElapsed(long ms) {
        if (ms < 60_000L) return String.format(Locale.ROOT, "%.1fs", ms / 1000f);
        long min = ms / 60_000L;
        float sec = (ms % 60_000L) / 1000f;
        return String.format(Locale.ROOT, "%dm %.1fs", min, sec);
    }

    private static String clean(String text, String fallback) {
        String value = text == null ? "" : text.trim();
        return value.isEmpty() ? fallback : value;
    }

    private void transitionLabel(String text) {
        if (text.equals(targetLabel)) return;
        targetLabel = text;
        label.animate().cancel();
        if (SpringMotion.isReducedMotion()) {
            label.setText(text); label.setAlpha(1f); label.setTranslationY(0f); return;
        }
        label.animate().alpha(.28f).translationY(-Ui.dp(getContext(), 2)).setDuration(85L).withEndAction(() -> {
            label.setText(text);
            label.setTranslationY(Ui.dp(getContext(), 2));
            label.animate().alpha(1f).translationY(0f).setDuration(150L).setInterpolator(SpringMotion.SOFT).start();
        }).start();
    }

    private void updateA11y() {
        String suffix = state == State.WORKING ? "，处理中" : state == State.DONE ? "，已完成" : state == State.ERROR ? "，失败" : "";
        setContentDescription(targetLabel + suffix);
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(ticker);
        super.onDetachedFromWindow();
    }

    private final class Grid extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        Grid(Context context) { super(context); }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float cell = Ui.dp(getContext(), 3.6f);
            float gap = Ui.dp(getContext(), 1.4f);
            float total = cell * 3f + gap * 2f;
            float ox = (getWidth() - total) * .5f;
            float oy = (getHeight() - total) * .5f;
            long now = SystemClock.elapsedRealtime();
            boolean reduced = SpringMotion.isReducedMotion();
            boolean settling = false;

            for (int i = 0; i < 9; i++) {
                int row = i / 3, col = i % 3;
                float cx = ox + col * (cell + gap) + cell * .5f;
                float cy = oy + row * (cell + gap) + cell * .5f;
                float opacity = .15f;
                float scale = 1f;
                int color = accent;

                if (state == State.WORKING) {
                    int unit = ORBIT[i];
                    if (unit < 0) {
                        opacity = .07f;
                    } else if (reduced) {
                        float p = ((now - startedAt) % 1400L) / 1400f;
                        opacity = .15f + .55f * (.5f - .5f * (float)Math.cos(p * Math.PI * 2f));
                    } else {
                        long local = Math.floorMod(now - startedAt - unit * STEP_MS, CYCLE_MS);
                        float p = local / (float)CYCLE_MS;
                        if (p < .13f) opacity = lerp(.15f, 1f, p / .13f);
                        else if (p < .31f) opacity = 1f;
                        else if (p < .45f) opacity = lerp(1f, .15f, (p - .31f) / .14f);
                        else opacity = .15f;
                    }
                } else if (state == State.DONE || state == State.ERROR) {
                    int target = state == State.DONE ? Ui.GREEN : Color.rgb(255, 92, 114);
                    float t;
                    if (reduced) {
                        t = 1f;
                    } else {
                        long local = now - settledAt - i * SETTLE_STAGGER_MS;
                        t = clamp(local / (float)SETTLE_CELL_MS);
                        t = t * t * (3f - 2f * t);
                        if (t < 1f) settling = true;
                    }
                    color = mixColor(accent, target, t);
                    opacity = lerp(.22f, 1f, t);
                    scale = lerp(.86f, 1f, t);
                }

                paint.setColor(Color.argb(Math.max(0, Math.min(255, Math.round(opacity * 255f))), Color.red(color), Color.green(color), Color.blue(color)));
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(cx, cy, cell * .5f * scale, paint);
            }

            if (state == State.WORKING || settling) postInvalidateOnAnimation();
        }

        private int mixColor(int a, int b, float t) {
            t = clamp(t);
            return Color.rgb(
                    Math.round(lerp(Color.red(a), Color.red(b), t)),
                    Math.round(lerp(Color.green(a), Color.green(b), t)),
                    Math.round(lerp(Color.blue(a), Color.blue(b), t)));
        }

        private float clamp(float v) { return Math.max(0f, Math.min(1f, v)); }
        private float lerp(float a, float b, float t) { return a + (b - a) * clamp(t); }
    }
}
