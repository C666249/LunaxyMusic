package com.xingyu.music.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.function.IntConsumer;
import java.util.function.BooleanSupplier;

/** Shared song-action menu. Only groups host actions; it never owns playback or library state. */
public final class NowPlayingActionsSheet extends LinearLayout {
    private final Context context;
    private final boolean playerScope;

    public NowPlayingActionsSheet(Context context, String title, String artist, View listeningToggle,
                                  int immersiveSeconds, String[] actions, Runnable openImmersiveBudget,
                                  BooleanSupplier toggleFavorite, IntConsumer select) {
        this(context, title, artist, listeningToggle, immersiveSeconds, actions,
                openImmersiveBudget, toggleFavorite, select, true);
    }

    /** Library/playlist/search surface: same glass grammar, no player-only header or budget. */
    public NowPlayingActionsSheet(Context context, String title, String artist, String[] actions,
                                  BooleanSupplier toggleFavorite, IntConsumer select) {
        this(context, title, artist, null, 0, actions, null, toggleFavorite, select, false);
    }

    private NowPlayingActionsSheet(Context context, String title, String artist, View listeningToggle,
                                   int immersiveSeconds, String[] actions, Runnable openImmersiveBudget,
                                   BooleanSupplier toggleFavorite, IntConsumer select, boolean playerScope) {
        super(context);
        this.context = context;
        this.playerScope = playerScope;
        setOrientation(VERTICAL);
        setPadding(dp(16), dp(8), dp(16), dp(11));
        setElevation(dp(10));
        if (android.os.Build.VERSION.SDK_INT >= 28) setAccessibilityPaneTitle(playerScope ? "正在播放菜单" : "歌曲操作菜单");

        View handle = new View(context);
        handle.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        handle.setBackground(Ui.round(Ui.withAlpha(Ui.TEXT_2, 80), 2f, context));
        LayoutParams grip = new LayoutParams(dp(30), dp(3));
        grip.gravity = Gravity.CENTER_HORIZONTAL;
        grip.bottomMargin = dp(11);
        addView(handle, grip);

        LinearLayout header = Ui.row(context);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(4), dp(3), 0, dp(4));
        LinearLayout identity = Ui.column(context);
        identity.setPadding(0, 0, playerScope ? dp(10) : 0, 0);
        TextView song = label(title, 18f, Ui.TEXT, true);
        if (!playerScope) {
            song.setSingleLine(false);
            song.setMaxLines(3);
            song.setEllipsize(TextUtils.TruncateAt.END);
        }
        if (android.os.Build.VERSION.SDK_INT >= 28) song.setAccessibilityHeading(true);
        identity.addView(song, new LayoutParams(-1, -2));
        if (artist != null && !artist.isEmpty()) {
            TextView artistLabel = label(artist, 12.5f, Ui.TEXT_2, false);
            LayoutParams artistBounds = new LayoutParams(-1, -2);
            artistBounds.topMargin = dp(5);
            identity.addView(artistLabel, artistBounds);
        }
        header.addView(identity, new LayoutParams(0, -2, 1f));
        if (playerScope) {
            FrameLayout toggleTarget = new FrameLayout(context);
            toggleTarget.addView(listeningToggle, Ui.frame(-1, -1, Gravity.CENTER));
            header.addView(toggleTarget, new LayoutParams(dp(116), dp(44)));
        }
        addView(header, new LayoutParams(-1, -2));

        ScrollView scroller = new ScrollView(context);
        scroller.setVerticalScrollBarEnabled(false);
        scroller.setOverScrollMode(OVER_SCROLL_IF_CONTENT_SCROLLS);
        scroller.setClipToPadding(false);
        LinearLayout body = Ui.column(context);
        scroller.addView(body, new ScrollView.LayoutParams(-1, -2));
        addView(scroller, new LayoutParams(-1, -2));

        rule(body, 6, 4);
        LinearLayout quick = Ui.row(context);
        int quickCount = 0;
        for (int i = 0; i < actions.length; i++) {
            final int index = i;
            Style style = style(actions[index]);
            if (isShortcut(style)) {
                quickCount++;
                ActionButton action=shortcut(actions[index], style, () -> select.accept(index));
                if (style == Style.FAVORITE || style == Style.UNFAVORITE) {
                    action.setOnClickListener(v -> syncFavorite(action, toggleFavorite.getAsBoolean(), true));
                }
                quick.addView(action, new LayoutParams(0, -1, 1f));
            }
        }
        // Equal widths at ordinary accessibility sizes; large text can scroll instead of shrinking
        // or dropping actions. This keeps the row a single semantic group at every font scale.
        float fontScale = getResources().getConfiguration().fontScale;
        quick.setMinimumWidth(quickCount * dp(52f * Math.max(1f, fontScale)));
        HorizontalScrollView rail = new HorizontalScrollView(context);
        rail.setHorizontalScrollBarEnabled(false);
        rail.setFillViewport(true);
        rail.setOverScrollMode(OVER_SCROLL_IF_CONTENT_SCROLLS);
        int railHeight = dp(62f + Math.max(0f, fontScale - 1f) * 24f);
        rail.addView(quick, new HorizontalScrollView.LayoutParams(-2, -1));
        body.addView(rail, new LayoutParams(-1, railHeight));
        rule(body, 5, 5);

        for (int i = 0; i < actions.length; i++) {
            final int index = i;
            String text = actions[index];
            Style style = style(text);
            if (isShortcut(style)) continue;
            if (style == Style.REMOVE) rule(body, 5, 5);
            IconView.Type icon = !playerScope && style == Style.INFO ? IconView.Type.INFO : style.icon;
            body.addView(listRow(text, null, icon, style == Style.REMOVE ? Ui.PINK : Ui.TEXT,
                    () -> select.accept(index)), new LayoutParams(-1, -2));
        }
        if (playerScope) {
            rule(body, 5, 4);
            body.addView(listRow("沉浸等待时间", immersiveSeconds + " 秒", IconView.Type.TUNE, Ui.TEXT,
                    openImmersiveBudget), new LayoutParams(-1, -2));
        }
    }

    private boolean isShortcut(Style style) {
        return style.shortcut != null && (playerScope || (style != Style.DOWNLOAD && style != Style.CANCEL));
    }

    private int dp(float value) { return Ui.dp(context, value); }

    private TextView label(String text, float size, int color, boolean bold) {
        TextView view = Ui.text(context, text, size, color, bold);
        view.setSingleLine();
        view.setEllipsize(TextUtils.TruncateAt.END);
        return view;
    }

    private void rule(LinearLayout parent, int above, int below) {
        View line = new View(context);
        line.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        line.setBackgroundColor(Ui.withAlpha(Ui.TEXT_2, AppearanceSystem.isLight() ? 38 : 46));
        LayoutParams bounds = new LayoutParams(-1, 1);
        bounds.setMargins(dp(5), dp(above), dp(5), dp(below));
        parent.addView(line, bounds);
    }

    private ActionButton shortcut(String full, Style style, Runnable activate) {
        ActionButton button = button(full, activate);
        button.setOrientation(VERTICAL);
        button.setGravity(Gravity.CENTER);
        int ink = style == Style.UNFAVORITE ? Ui.PINK : Ui.TEXT;
        IconView icon = new IconView(context, style.icon, ink);
        if (style == Style.UNFAVORITE) icon.setFavoriteState(true, false);
        button.addView(icon, new LayoutParams(dp(27), dp(27)));
        TextView title = Ui.text(context, style.shortcut, 11.5f, ink, false);
        title.setGravity(Gravity.CENTER);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        LayoutParams caption = new LayoutParams(-1, -2);
        caption.topMargin = dp(5);
        button.addView(title, caption);
        return button;
    }

    private void syncFavorite(ActionButton button, boolean saved, boolean animate) {
        IconView icon=(IconView)button.getChildAt(0);
        TextView title=(TextView)button.getChildAt(1);
        int ink=saved ? Ui.PINK : Ui.TEXT;
        button.setContentDescription(saved ? "取消收藏" : "收藏");
        title.setText(saved ? "已收藏" : "收藏");
        title.setTextColor(ink);
        icon.setIconColor(ink);
        icon.setFavoriteState(saved, animate);
    }

    private ActionButton listRow(String text, String value, IconView.Type type, int ink, Runnable activate) {
        ActionButton button = button(value == null ? text : text + "，" + value, activate);
        button.setOrientation(HORIZONTAL);
        button.setGravity(Gravity.CENTER_VERTICAL);
        button.setMinimumHeight(dp(47));
        button.setPadding(dp(6), dp(9), dp(8), dp(9));
        IconView icon = new IconView(context, type, ink);
        button.addView(icon, new LayoutParams(dp(24), dp(24)));
        TextView name = Ui.text(context, text, 14.5f, ink, false);
        LayoutParams title = new LayoutParams(0, -2, 1f);
        title.leftMargin = dp(12);
        button.addView(name, title);
        if (value != null) {
            TextView status = label(value, 12.5f, Ui.TEXT_2, false);
            LayoutParams slot = new LayoutParams(-2, -2);
            slot.leftMargin = dp(8);
            button.addView(status, slot);
            IconView forward = new IconView(context, IconView.Type.BACK, Ui.TEXT_2);
            forward.setRotation(180f);
            button.addView(forward, new LayoutParams(dp(18), dp(18)));
        }
        return button;
    }

    private ActionButton button(String description, Runnable activate) {
        ActionButton view = new ActionButton(context);
        view.setContentDescription(description);
        view.setFocusable(true);
        view.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        view.setOnClickListener(v -> activate.run());
        // No actual button frame at rest: just a bounded focus/press wash and the host's press motion.
        view.setBackground(new RippleDrawable(ColorStateList.valueOf(Ui.withAlpha(Ui.TEXT, 37)),
                null, Ui.round(Color.WHITE, 13f, context)));
        Ui.applyRipple(view, Color.TRANSPARENT);
        return view;
    }

    private static final class ActionButton extends LinearLayout {
        ActionButton(Context context) { super(context); }
        @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            info.setClassName("android.widget.Button");
        }
    }

    private enum Style {
        FAVORITE("收藏", IconView.Type.HEART),
        UNFAVORITE("已收藏", IconView.Type.HEART),
        NEXT("下一首", IconView.Type.NEXT),
        QUEUE("加队列", IconView.Type.PLAYLIST),
        PLAYLIST("加歌单", IconView.Type.LAYERS),
        DOWNLOAD("下载", IconView.Type.DOWNLOAD),
        CANCEL("取消下载", IconView.Type.CLOSE),
        LAYOUT(null, IconView.Type.GRID),
        LYRICS(null, IconView.Type.TUNE),
        TIMER(null, IconView.Type.BELL),
        DESKTOP(null, IconView.Type.MUSIC),
        REMOVE(null, IconView.Type.DELETE),
        INFO(null, IconView.Type.MORE),
        REASON(null, IconView.Type.SPARK);

        final String shortcut;
        final IconView.Type icon;
        Style(String shortcut, IconView.Type icon) { this.shortcut = shortcut; this.icon = icon; }
    }

    private static Style style(String text) {
        return switch (text) {
            case "收藏" -> Style.FAVORITE;
            case "取消收藏" -> Style.UNFAVORITE;
            case "下一首播放" -> Style.NEXT;
            case "加入播放列表" -> Style.QUEUE;
            case "添加到歌单" -> Style.PLAYLIST;
            case "下载到离线" -> Style.DOWNLOAD;
            case "取消下载" -> Style.CANCEL;
            case "切换全览模式", "切换收纳模式" -> Style.LAYOUT;
            case "歌词显示设置" -> Style.LYRICS;
            case "开启桌面歌词", "桌面歌词设置" -> Style.DESKTOP;
            case "删除离线下载", "从离线库移除", "从该歌单删除" -> Style.REMOVE;
            case "为什么推荐这首" -> Style.REASON;
            default -> text.startsWith("定时关闭") ? Style.TIMER : Style.INFO;
        };
    }
}
