package com.xingyu.music.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.xingyu.music.data.AgentConversationStore;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Native sliding conversation drawer with foggy blue-purple styling and custom modal surfaces. */
public final class AgentSessionDrawer extends FrameLayout {
    public interface Callbacks {
        void onNew();
        void onSelect(String id);
        void onRename(String id, String title);
        void onDelete(String id);
    }

    private Callbacks callbacks;
    private final View scrim;
    private final FrameLayout drawer;
    private final LinearLayout list;
    private final EditText search;
    private final TextView footer;
    private final TextView plusFab;
    private final FrameLayout overlay;
    private ValueAnimator animator;
    private float openProgress;
    private boolean rowRevealPlayed;
    private int widthPx;
    private String selectedId = "";
    private boolean busy;
    private List<AgentConversationStore.Conversation> conversations = new ArrayList<>();

    public AgentSessionDrawer(Context c) {
        super(c);
        setClickable(false);
        setVisibility(GONE);

        scrim = new View(c);
        scrim.setBackgroundColor(Color.BLACK);
        scrim.setAlpha(0f);
        scrim.setOnClickListener(v -> animateTo(0f));
        addView(scrim, new FrameLayout.LayoutParams(-1, -1));

        drawer = new FrameLayout(c);
        GradientDrawable backdrop = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{Color.rgb(20, 31, 50), Color.rgb(9, 18, 33), Color.rgb(60, 34, 91)});
        float corner = dp(30);
        backdrop.setCornerRadii(new float[]{0, 0, corner, corner, corner, corner, 0, 0});
        backdrop.setStroke(dp(1), Color.argb(28, 196, 222, 255));
        drawer.setBackground(backdrop);
        drawer.setElevation(dp(24));
        drawer.setClipToOutline(true);
        addView(drawer, new FrameLayout.LayoutParams(dp(328), -1, Gravity.LEFT));
        drawer.addView(new AgentDrawerAuroraView(c), new FrameLayout.LayoutParams(-1, -1));

        LinearLayout full = new LinearLayout(c);
        full.setOrientation(LinearLayout.VERTICAL);
        full.setPadding(dp(22), dp(22), dp(18), dp(16));
        drawer.addView(full, new FrameLayout.LayoutParams(-1, -1));

        TextView overline = text("LUNAXY   /   LIBRARY", 10.2f, Color.rgb(173, 205, 235), true);
        overline.setLetterSpacing(.23f);
        full.addView(overline, rowHeight(24));

        LinearLayout searchSurface = new LinearLayout(c);
        searchSurface.setGravity(Gravity.CENTER_VERTICAL);
        searchSurface.setOrientation(LinearLayout.HORIZONTAL);
        searchSurface.setPadding(0, 0, 0, 0);
        searchSurface.setBackground(fogSurface(false));
        IconView glass = new IconView(c, IconView.Type.SEARCH, Color.rgb(166, 186, 210));
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(dp(23), dp(23));
        iconParams.leftMargin = dp(13);
        searchSurface.addView(glass, iconParams);
        search = new EditText(c);
        search.setSingleLine(true);
        search.setTextColor(Color.WHITE);
        search.setHintTextColor(Color.rgb(136, 154, 176));
        search.setTextSize(13.2f);
        search.setHint("搜索历史对话");
        search.setPadding(dp(7), 0, dp(11), 0);
        search.setBackgroundColor(Color.TRANSPARENT);
        searchSurface.addView(search, new LinearLayout.LayoutParams(0, -1, 1f));
        LinearLayout.LayoutParams searchParams = rowHeight(46);
        searchParams.topMargin = dp(12);
        full.addView(searchSurface, searchParams);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { renderList(); }
            @Override public void afterTextChanged(Editable e) { }
        });

        View divider = new View(c);
        divider.setBackgroundColor(Color.argb(40, 183, 206, 238));
        LinearLayout.LayoutParams dividerParams = rowHeight(1);
        dividerParams.topMargin = dp(14);
        dividerParams.bottomMargin = dp(10);
        full.addView(divider, dividerParams);

        ScrollView scroller = new ScrollView(c);
        scroller.setFillViewport(true);
        scroller.setVerticalScrollBarEnabled(false);
        scroller.setClipToPadding(false);
        scroller.setPadding(0, 0, 0, dp(12));
        list = new LinearLayout(c);
        list.setOrientation(LinearLayout.VERTICAL);
        scroller.addView(list, new ScrollView.LayoutParams(-1, -2));
        full.addView(scroller, new LinearLayout.LayoutParams(-1, 0, 1f));

        footer = text("", 10.5f, Color.rgb(153, 167, 186), false);
        footer.setGravity(Gravity.CENTER_VERTICAL);

        plusFab = text("＋", 22f, Color.WHITE, true);
        plusFab.setGravity(Gravity.CENTER);
        plusFab.setPadding(0, 0, 0, dp(2));
        GradientDrawable plusBg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{Color.rgb(83, 133, 221), Color.rgb(112, 79, 209)});
        plusBg.setCornerRadius(dp(26));
        plusBg.setStroke(dp(1), Color.argb(65, 226, 235, 255));
        plusFab.setBackground(plusBg);
        Ui.applyRipple(plusFab, Color.argb(55, 196, 223, 255));
        plusFab.setOnClickListener(v -> {
            if (busy) {
                setFooterMessage("当前任务完成后可以切换会话");
                return;
            }
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            try {
                if (!SpringMotion.isReducedMotion()) {
                    plusFab.animate().cancel();
                    plusFab.animate().rotationBy(90f).scaleX(.92f).scaleY(.92f)
                            .setDuration(190L).setInterpolator(SpringMotion.SOFT)
                            .withEndAction(() -> {
                                plusFab.setRotation(0f);
                                plusFab.animate().scaleX(1f).scaleY(1f).setDuration(160L)
                                        .setInterpolator(SpringMotion.SOFT).start();
                                if (callbacks != null) callbacks.onNew();
                            }).start();
                    return;
                }
            } catch (Throwable ignored) { }
            if (callbacks != null) callbacks.onNew();
        });

        LinearLayout bottom = new LinearLayout(c);
        bottom.setOrientation(LinearLayout.HORIZONTAL);
        bottom.setGravity(Gravity.CENTER_VERTICAL);
        bottom.addView(footer, new LinearLayout.LayoutParams(0, dp(34), 1f));
        bottom.addView(plusFab, new LinearLayout.LayoutParams(dp(52), dp(52)));
        LinearLayout.LayoutParams bottomParams = new LinearLayout.LayoutParams(-1, -2);
        bottomParams.topMargin = dp(4);
        full.addView(bottom, bottomParams);

        overlay = new FrameLayout(c);
        overlay.setVisibility(GONE);
        overlay.setClickable(true);
        View overlayScrim = new View(c);
        overlayScrim.setBackgroundColor(Color.argb(78, 5, 7, 14));
        overlayScrim.setOnClickListener(v -> dismissOverlay());
        overlay.addView(overlayScrim, new FrameLayout.LayoutParams(-1, -1));
        drawer.addView(overlay, new FrameLayout.LayoutParams(-1, -1));

        setProgress(0f);
    }

    private int dp(float value) { return Ui.dp(getContext(), value); }
    private LinearLayout.LayoutParams rowHeight(int height) { return new LinearLayout.LayoutParams(-1, dp(height)); }
    private TextView text(String s, float size, int color, boolean bold) {
        TextView v = Ui.text(getContext(), s, size, color, bold);
        v.setIncludeFontPadding(false);
        return v;
    }
    private void setFooterMessage(String value) { footer.setText(value == null ? "" : value); }

    public void setCallbacks(Callbacks cb) { callbacks = cb; }
    public float progress() { return openProgress; }
    public int drawerWidth() { return widthPx == 0 ? dp(328) : widthPx; }

    public void bind(List<AgentConversationStore.Conversation> entries, String selected, boolean executing) {
        conversations = entries == null ? new ArrayList<>() : new ArrayList<>(entries);
        Collections.sort(conversations, (a, b) -> Long.compare(b.updatedAt, a.updatedAt));
        selectedId = selected == null ? "" : selected;
        busy = executing;
        setFooterMessage(executing ? "正在处理 · 暂不可切换" : "");
        renderList();
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w > 0) {
            widthPx = Math.min(dp(354), Math.round(w * .86f));
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) drawer.getLayoutParams();
            lp.width = widthPx;
            drawer.setLayoutParams(lp);
            setProgress(openProgress);
        }
    }

    public void haltAnimation() {
        if (animator != null) {
            animator.cancel();
            animator = null;
        }
    }

    public void setProgress(float p) {
        openProgress = Math.max(0f, Math.min(1f, p));
        if (openProgress > 0f && getVisibility() != VISIBLE) setVisibility(VISIBLE);
        drawer.setTranslationX(-drawerWidth() * (1f - openProgress));
        scrim.setAlpha(openProgress * .50f);
        if (openProgress > .92f && !rowRevealPlayed) {
            rowRevealPlayed = true;
            revealConversationRows();
        }
        if (openProgress <= .001f) {
            rowRevealPlayed = false;
            dismissOverlay();
            setVisibility(GONE);
        }
    }

    public void animateTo(float target) {
        haltAnimation();
        float to = Math.max(0f, Math.min(1f, target));
        float from = openProgress;
        if (Math.abs(to - from) < .002f) { setProgress(to); return; }
        if (SpringMotion.isReducedMotion()) { setProgress(to); return; }
        // Finger-followed position -> calm, interruptible, monotonic settling.
        // No overshooting spring when the scrim is tapped to dismiss.
        float distance = Math.abs(to - from);
        animator = ValueAnimator.ofFloat(from, to);
        animator.setDuration(Math.max(135L, Math.round(70f + 285f * distance)));
        animator.setInterpolator(new android.view.animation.PathInterpolator(.22f, .76f, .22f, 1f));
        animator.addUpdateListener(a -> setProgress((Float) a.getAnimatedValue()));
        animator.start();
    }

    private void revealConversationRows() {
        if (SpringMotion.isReducedMotion()) return;
        int count = Math.min(18, list.getChildCount());
        for (int i = 0; i < count; i++) {
            View row = list.getChildAt(i);
            if (row == null) continue;
            row.animate().cancel();
            row.setAlpha(0f);
            row.setTranslationX(-dp(9));
            row.animate().alpha(1f).translationX(0f)
                    .setStartDelay(i * 18L).setDuration(240L)
                    .setInterpolator(SpringMotion.SOFT).start();
        }
    }

    private void animateSurface(View surface) {
        if (surface == null || SpringMotion.isReducedMotion()) return;
        surface.animate().cancel();
        surface.setAlpha(0f);
        surface.setScaleX(.95f); surface.setScaleY(.95f);
        surface.setTranslationY(dp(8));
        surface.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f)
                .setDuration(240L).setInterpolator(SpringMotion.SOFT).start();
    }

    private void renderList() {
        list.removeAllViews();
        String filter = search.getText() == null ? "" : search.getText().toString().trim().toLowerCase(Locale.ROOT);
        int displayed = 0;
        for (AgentConversationStore.Conversation c : conversations) {
            String titleText = c.title == null || c.title.trim().isEmpty() ? "新对话" : c.title.trim();
            String previewText = c.preview == null ? "" : c.preview;
            if (!filter.isEmpty()
                    && !titleText.toLowerCase(Locale.ROOT).contains(filter)
                    && !previewText.toLowerCase(Locale.ROOT).contains(filter)) continue;

            boolean selected = c.id.equals(selectedId);
            LinearLayout row = new LinearLayout(getContext());
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(4), 0, dp(4));
            Ui.applyRipple(row, Color.argb(24, 164, 220, 255));

            View marker = new View(getContext());
            marker.setBackground(Ui.round(selected ? Color.rgb(156, 222, 255) : Color.argb(0, 0, 0, 0), 2.5f, getContext()));
            LinearLayout.LayoutParams markerParams = new LinearLayout.LayoutParams(dp(3), dp(18));
            markerParams.rightMargin = dp(10);
            row.addView(marker, markerParams);

            TextView name = text(titleText, 14.0f, selected ? Color.WHITE : Color.rgb(217, 225, 239), true);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            row.addView(name, new LinearLayout.LayoutParams(0, dp(28), 1f));

            TextView option = text("⋯", 21f, Color.rgb(157, 173, 190), true);
            option.setGravity(Gravity.CENTER);
            option.setContentDescription("会话操作");
            row.addView(option, new LinearLayout.LayoutParams(dp(34), dp(28)));
            list.addView(row, new LinearLayout.LayoutParams(-1, dp(38)));

            View rowDivider = new View(getContext());
            rowDivider.setBackgroundColor(Color.argb(selected ? 44 : 18, 179, 201, 235));
            list.addView(rowDivider, new LinearLayout.LayoutParams(-1, 1));

            row.setOnClickListener(v -> {
                if (busy) {
                    setFooterMessage("当前任务完成后可以切换会话");
                    return;
                }
                v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                if (callbacks != null) callbacks.onSelect(c.id);
            });
            option.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                showConversationMenu(c, v);
            });
            displayed++;
        }
        if (displayed == 0) {
            TextView empty = text("没有匹配的对话", 12.8f, Color.rgb(199, 213, 228), true);
            empty.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(34));
            lp.topMargin = dp(10);
            list.addView(empty, lp);
        }
    }

    private GradientDrawable fogSurface(boolean stronger) {
        GradientDrawable gd = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                stronger
                        ? new int[]{Color.argb(232, 20, 29, 50), Color.argb(220, 17, 24, 46), Color.argb(212, 49, 31, 84)}
                        : new int[]{Color.argb(198, 17, 29, 52), Color.argb(184, 14, 24, 45), Color.argb(174, 48, 31, 82)});
        gd.setCornerRadius(dp(stronger ? 22 : 16));
        gd.setStroke(dp(1), Color.argb(stronger ? 44 : 30, 202, 223, 255));
        return gd;
    }

    private TextView actionText(String value, boolean destructive) {
        TextView tv = text(value, 14.8f, destructive ? Color.rgb(255, 176, 176) : Color.WHITE, true);
        tv.setPadding(dp(18), dp(14), dp(18), dp(14));
        tv.setGravity(Gravity.CENTER_VERTICAL);
        Ui.applyRipple(tv, Color.argb(44, 196, 223, 255));
        return tv;
    }

    private void dismissOverlay() {
        overlay.removeAllViews();
        View overlayScrim = new View(getContext());
        overlayScrim.setBackgroundColor(Color.argb(78, 5, 7, 14));
        overlayScrim.setOnClickListener(v -> dismissOverlay());
        overlay.addView(overlayScrim, new FrameLayout.LayoutParams(-1, -1));
        overlay.setVisibility(GONE);
    }

    private void showCenteredSheet(View card) {
        overlay.setVisibility(VISIBLE);
        overlay.addView(card, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
    }

    private void showConversationMenu(AgentConversationStore.Conversation c, View anchor) {
        if (busy) { setFooterMessage("处理完成后可以编辑会话"); return; }
        dismissOverlay();
        LinearLayout card = new LinearLayout(getContext());
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(fogSurface(true));
        card.setPadding(0, dp(8), 0, dp(8));
        TextView rename = actionText("重命名", false);
        TextView delete = actionText("删除对话", true);
        rename.setOnClickListener(v -> showRename(c));
        delete.setOnClickListener(v -> showDelete(c));
        card.addView(rename, new LinearLayout.LayoutParams(-1, -2));
        View divider = new View(getContext());
        divider.setBackgroundColor(Color.argb(32, 196, 214, 235));
        card.addView(divider, new LinearLayout.LayoutParams(-1, 1));
        card.addView(delete, new LinearLayout.LayoutParams(-1, -2));
        int menuWidth = Math.min(dp(204), drawerWidth() - dp(36));
        int[] at = new int[2], origin = new int[2];
        anchor.getLocationOnScreen(at);
        drawer.getLocationOnScreen(origin);
        int left = Math.max(dp(12), Math.min(drawerWidth() - menuWidth - dp(12), at[0] - origin[0] + anchor.getWidth() - menuWidth));
        int y = at[1] - origin[1] + anchor.getHeight() + dp(3);
        int estimatedHeight = dp(110);
        if (y + estimatedHeight > drawer.getHeight() - dp(20)) y = at[1] - origin[1] - estimatedHeight - dp(5);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(menuWidth, -2, Gravity.TOP | Gravity.LEFT);
        lp.leftMargin = left; lp.topMargin = Math.max(dp(12), y);
        overlay.setVisibility(VISIBLE);
        overlay.addView(card, lp);
        animateSurface(card);
    }

    private void showRename(AgentConversationStore.Conversation c) {
        if (busy) { setFooterMessage("处理完成后可以编辑会话"); return; }
        dismissOverlay();
        LinearLayout shell = new LinearLayout(getContext());
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setPadding(dp(18), dp(18), dp(18), dp(12));
        shell.setBackground(fogSurface(true));
        TextView title = text("重命名对话", 18f, Color.WHITE, true);
        shell.addView(title, new LinearLayout.LayoutParams(-1, -2));
        TextView hint = text("修改名称后会立即保存到本机。", 11.2f, Color.rgb(171, 184, 207), false);
        LinearLayout.LayoutParams hintLp = new LinearLayout.LayoutParams(-1, -2);
        hintLp.topMargin = dp(6);
        shell.addView(hint, hintLp);

        EditText field = new EditText(getContext());
        field.setSingleLine(true);
        field.setText(c.title == null || c.title.trim().isEmpty() ? "新对话" : c.title.trim());
        field.setSelection(field.length());
        field.setTextColor(Color.WHITE);
        field.setHintTextColor(Color.rgb(137, 154, 177));
        field.setTextSize(14.5f);
        field.setPadding(dp(14), dp(12), dp(14), dp(12));
        field.setBackground(fogSurface(false));
        LinearLayout.LayoutParams fieldLp = new LinearLayout.LayoutParams(-1, -2);
        fieldLp.topMargin = dp(14);
        shell.addView(field, fieldLp);

        View divider = new View(getContext());
        divider.setBackgroundColor(Color.argb(34, 196, 214, 235));
        LinearLayout.LayoutParams dividerLp = new LinearLayout.LayoutParams(-1, 1);
        dividerLp.topMargin = dp(14);
        shell.addView(divider, dividerLp);

        LinearLayout buttons = new LinearLayout(getContext());
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.CENTER_VERTICAL);
        TextView cancel = text("取消", 15f, Color.rgb(188, 169, 247), true);
        cancel.setGravity(Gravity.CENTER);
        cancel.setPadding(dp(12), dp(13), dp(12), dp(13));
        Ui.applyRipple(cancel, Color.argb(44, 196, 223, 255));
        cancel.setOnClickListener(v -> dismissOverlay());
        TextView save = text("保存", 15f, Color.rgb(200, 184, 255), true);
        save.setGravity(Gravity.CENTER);
        save.setPadding(dp(12), dp(13), dp(12), dp(13));
        Ui.applyRipple(save, Color.argb(44, 196, 223, 255));
        save.setOnClickListener(v -> {
            String value = field.getText() == null ? "" : field.getText().toString().trim();
            if (callbacks != null) callbacks.onRename(c.id, value);
            dismissOverlay();
        });
        buttons.addView(new View(getContext()), new LinearLayout.LayoutParams(0, 1, 1f));
        buttons.addView(cancel, new LinearLayout.LayoutParams(-2, -2));
        buttons.addView(save, new LinearLayout.LayoutParams(-2, -2));
        shell.addView(buttons, new LinearLayout.LayoutParams(-1, -2));

        overlay.setVisibility(VISIBLE);
        overlay.addView(shell, new FrameLayout.LayoutParams(Math.min(dp(290), drawerWidth() - dp(34)), -2, Gravity.CENTER));
        animateSurface(shell);
    }

    private void showDelete(AgentConversationStore.Conversation c) {
        if (busy) { setFooterMessage("处理完成后可以编辑会话"); return; }
        dismissOverlay();
        LinearLayout shell = new LinearLayout(getContext());
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setPadding(dp(18), dp(18), dp(18), dp(12));
        shell.setBackground(fogSurface(true));
        TextView title = text("删除这段对话？", 18f, Color.WHITE, true);
        shell.addView(title, new LinearLayout.LayoutParams(-1, -2));
        TextView note = text("聊天内容只会从这台设备移除，其他会话不受影响。", 11.2f, Color.rgb(171, 184, 207), false);
        LinearLayout.LayoutParams noteLp = new LinearLayout.LayoutParams(-1, -2);
        noteLp.topMargin = dp(8);
        shell.addView(note, noteLp);
        View divider = new View(getContext());
        divider.setBackgroundColor(Color.argb(34, 196, 214, 235));
        LinearLayout.LayoutParams dividerLp = new LinearLayout.LayoutParams(-1, 1);
        dividerLp.topMargin = dp(14);
        shell.addView(divider, dividerLp);
        LinearLayout buttons = new LinearLayout(getContext());
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.CENTER_VERTICAL);
        TextView cancel = text("取消", 15f, Color.rgb(188, 169, 247), true);
        cancel.setGravity(Gravity.CENTER);
        cancel.setPadding(dp(12), dp(13), dp(12), dp(13));
        Ui.applyRipple(cancel, Color.argb(44, 196, 223, 255));
        cancel.setOnClickListener(v -> dismissOverlay());
        TextView del = text("删除", 15f, Color.rgb(255, 176, 176), true);
        del.setGravity(Gravity.CENTER);
        del.setPadding(dp(12), dp(13), dp(12), dp(13));
        Ui.applyRipple(del, Color.argb(44, 255, 138, 138));
        del.setOnClickListener(v -> {
            if (callbacks != null) callbacks.onDelete(c.id);
            dismissOverlay();
        });
        buttons.addView(new View(getContext()), new LinearLayout.LayoutParams(0, 1, 1f));
        buttons.addView(cancel, new LinearLayout.LayoutParams(-2, -2));
        buttons.addView(del, new LinearLayout.LayoutParams(-2, -2));
        shell.addView(buttons, new LinearLayout.LayoutParams(-1, -2));
        overlay.setVisibility(VISIBLE);
        overlay.addView(shell, new FrameLayout.LayoutParams(Math.min(dp(290), drawerWidth() - dp(34)), -2, Gravity.CENTER));
        animateSurface(shell);
    }
}
