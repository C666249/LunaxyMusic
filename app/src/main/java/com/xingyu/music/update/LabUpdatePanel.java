package com.xingyu.music.update;

import android.content.res.ColorStateList;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.xingyu.music.MainActivity;
import com.xingyu.music.ui.Ui;

/** In-app update surface; Android still supplies its own package-install confirmation. */
final class LabUpdatePanel {
    private final MainActivity host;
    private final LinearLayout card;
    private ProgressBar progress;
    private TextView downloadPercent;

    LabUpdatePanel(MainActivity host, String title, String description) {
        this.host = host;
        card = Ui.column(host);
        int pad = Ui.dp(host, 20);
        card.setPadding(pad, pad, pad, pad);
        TextView heading = Ui.text(host, title, 18f, Ui.TEXT, true);
        card.addView(heading, Ui.lp(-1, -2));
        TextView message = Ui.text(host, description, 13f, Ui.TEXT_2, false);
        message.setLineSpacing(Ui.dp(host, 3), 1f);
        LinearLayout.LayoutParams text = Ui.lp(-1, -2);
        text.topMargin = Ui.dp(host, 10);
        card.addView(message, text);
    }

    void addProgress(boolean indeterminate) {
        progress = new ProgressBar(host, null, android.R.attr.progressBarStyleHorizontal);
        progress.setIndeterminate(indeterminate);
        progress.setIndeterminateTintList(ColorStateList.valueOf(Ui.CYAN));
        progress.setProgressTintList(ColorStateList.valueOf(Ui.CYAN));
        progress.setMax(UpdateDownloadProgress.COMPLETE);
        if (!indeterminate) {
            downloadPercent = Ui.text(host, "下载进度  " + UpdateDownloadProgress.label(0), 20f, Ui.TEXT, true);
            downloadPercent.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            downloadPercent.setVisibility(View.VISIBLE);
            downloadPercent.setSingleLine(true);
            downloadPercent.setMinHeight(Ui.dp(host, 32));
            downloadPercent.setFontFeatureSettings("tnum");
            LinearLayout.LayoutParams labelParams = Ui.lp(-1, -2);
            labelParams.topMargin = Ui.dp(host, 10);
            card.addView(downloadPercent, labelParams);
        }
        LinearLayout.LayoutParams params = Ui.lp(-1, Ui.dp(host, 22));
        params.topMargin = Ui.dp(host, indeterminate ? 10 : 2);
        card.addView(progress, params);
    }

    void setProgress(int value) {
        if (progress != null) progress.setProgress(value);
        if (downloadPercent != null) {
            downloadPercent.setVisibility(View.VISIBLE);
            downloadPercent.setText("下载进度  " + UpdateDownloadProgress.label(value));
        }
    }

    void cancelOnDismiss(Runnable cancel) {
        card.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View view) {}
            @Override public void onViewDetachedFromWindow(View view) { cancel.run(); }
        });
    }

    void actions(String secondary, Runnable cancel, String primary, Runnable accept) {
        LinearLayout row = Ui.row(host);
        row.setGravity(Gravity.END);
        addAction(row, secondary, Ui.TEXT_2, cancel);
        if (primary != null) addAction(row, primary, Ui.CYAN, accept);
        LinearLayout.LayoutParams params = Ui.lp(-1, Ui.dp(host, 46));
        params.topMargin = Ui.dp(host, 16);
        card.addView(row, params);
    }

    private void addAction(LinearLayout row, String label, int color, Runnable action) {
        TextView button = Ui.text(host, label, 13f, color, true);
        button.setGravity(Gravity.CENTER);
        button.setPadding(Ui.dp(host, 14), 0, Ui.dp(host, 14), 0);
        host.applyStudioLightFrost(button, 16f, true);
        button.setFocusable(true);
        Ui.applyRipple(button, color);
        button.setOnClickListener(v -> { dismiss(); if (action != null) action.run(); });
        LinearLayout.LayoutParams params = Ui.lp(-2, -1);
        if (row.getChildCount() > 0) params.leftMargin = Ui.dp(host, 8);
        row.addView(button, params);
    }

    void show() { host.presentLabUpdatePanel(card); }
    boolean isShowing() { return card.isAttachedToWindow() && card.isShown(); }
    void dismiss() { host.dismissLabUpdatePanel(card); }
}
