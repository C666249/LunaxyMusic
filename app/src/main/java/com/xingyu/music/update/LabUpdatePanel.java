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
    private final TextView message;
    private TextView stats, transferMode;
    private LinearLayout laneRow, actionRow;
    private final ProgressBar[] laneBars=new ProgressBar[4];
    private final TextView[] laneLabels=new TextView[4],laneStates=new TextView[4];
    private final LinearLayout[] laneCards=new LinearLayout[4];

    LabUpdatePanel(MainActivity host, String title, String description) {
        this.host = host;
        card = Ui.column(host);
        int pad = Ui.dp(host, 20);
        card.setPadding(pad, pad, pad, pad);
        TextView heading = Ui.text(host, title, 18f, Ui.TEXT, true);
        card.addView(heading, Ui.lp(-1, -2));
        message = Ui.text(host, description, 13f, Ui.TEXT_2, false);
        message.setLineSpacing(Ui.dp(host, 3), 1f);
        LinearLayout.LayoutParams text = Ui.lp(-1, -2);
        text.topMargin = Ui.dp(host, 10);
        card.addView(message, text);
    }

    void addReleaseNotes(String notes) {
        TextView label=Ui.text(host,"本次更新",14f,Ui.TEXT,true);
        LinearLayout.LayoutParams top=Ui.lp(-1,-2);
        top.topMargin=Ui.dp(host,16);
        card.addView(label,top);
        TextView body=Ui.text(host,notes,14f,Ui.TEXT_2,false);
        body.setLineSpacing(Ui.dp(host,4),1f);
        android.widget.ScrollView scroll=new android.widget.ScrollView(host);
        scroll.addView(body,new android.widget.ScrollView.LayoutParams(-1,-2));
        // Shrink the scrollable area first, keeping both actions reachable.
        LinearLayout.LayoutParams region=Ui.lp(-1,-2);
        region.weight=1f;
        region.topMargin=Ui.dp(host,6);
        card.addView(scroll,region);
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

    boolean belongsTo(MainActivity a){return host==a;}
    void addLanes(){
        stats=Ui.text(host,"0.0 MB · 等待连接",12f,Ui.TEXT_2,false);stats.setFontFeatureSettings("tnum");
        LinearLayout.LayoutParams sp=Ui.lp(-1,-2);sp.topMargin=Ui.dp(host,5);card.addView(stats,sp);
        transferMode=Ui.text(host,"检测服务器分段能力",11.5f,Ui.TEXT_2,true);
        LinearLayout.LayoutParams mp=Ui.lp(-1,-2);mp.topMargin=Ui.dp(host,17);card.addView(transferMode,mp);
        laneRow=Ui.row(host);laneRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lp=Ui.lp(-1,-2);lp.topMargin=Ui.dp(host,8);card.addView(laneRow,lp);
        for(int i=0;i<4;i++){
            LinearLayout lane=Ui.column(host);laneCards[i]=lane;
            lane.setPadding(Ui.dp(host,7),Ui.dp(host,8),Ui.dp(host,7),Ui.dp(host,8));
            // One live glass surface on the parent; the four tracks are lightweight translucent insets.
            android.graphics.drawable.GradientDrawable inset=new android.graphics.drawable.GradientDrawable();
            inset.setCornerRadius(Ui.dp(host,12));inset.setColor(0x18888888);
            inset.setStroke(Ui.dp(host,1),0x26888888);lane.setBackground(inset);
            LinearLayout.LayoutParams cl=new LinearLayout.LayoutParams(0,-2,1f);if(i>0)cl.leftMargin=Ui.dp(host,5);laneRow.addView(lane,cl);
            laneLabels[i]=Ui.text(host,String.format(java.util.Locale.ROOT,"%02d",i+1),10.8f,Ui.TEXT,true);
            laneLabels[i].setGravity(Gravity.CENTER);laneLabels[i].setSingleLine(true);laneLabels[i].setFontFeatureSettings("tnum");lane.addView(laneLabels[i],Ui.lp(-1,-2));
            ProgressBar bar=new ProgressBar(host,null,android.R.attr.progressBarStyleHorizontal);
            bar.setMax(1000);bar.setProgressTintList(ColorStateList.valueOf(Ui.CYAN));bar.setIndeterminate(false);laneBars[i]=bar;
            LinearLayout.LayoutParams bp=Ui.lp(-1,Ui.dp(host,10));bp.topMargin=Ui.dp(host,4);lane.addView(bar,bp);
            laneStates[i]=Ui.text(host,"等待",9.6f,Ui.TEXT_2,false);laneStates[i].setGravity(Gravity.CENTER);
            laneStates[i].setSingleLine(true);laneStates[i].setEllipsize(android.text.TextUtils.TruncateAt.END);lane.addView(laneStates[i],Ui.lp(-1,-2));
        }
        laneRow.setVisibility(View.GONE);
    }
    void stage(String value){message.setText(value);if(transferMode!=null)transferMode.setText(value);}
    private static String bytes(long n){
        return String.format(java.util.Locale.ROOT,n>=1048576?"%.2f MB":"%.0f KB",n>=1048576?n/1048576.0:n/1024.0);
    }
    void updateDownload(RangeApkDownload.Snapshot s){
        stage(s.stage);setProgress(UpdateDownloadProgress.inTenths(s.received,s.total));
        if(stats==null)return;
        long seconds=s.bytesPerSecond>0?(s.total-s.received+s.bytesPerSecond-1)/s.bytesPerSecond:-1;
        stats.setText(String.format(java.util.Locale.ROOT,"%.1f / %.1f MB   ·   %s\n%s",
            s.received/1048576.0,s.total/1048576.0,s.bytesPerSecond>0?bytes(s.bytesPerSecond)+"/s":"等待数据",
            s.received==s.total?"已接收全部数据":seconds<0?"剩余时间估算中":String.format(java.util.Locale.ROOT,"预计剩余 %d 分 %02d 秒",seconds/60,seconds%60)));
        if(s.stage.startsWith("检测")){laneRow.setVisibility(View.GONE);return;}
        laneRow.setVisibility(View.VISIBLE);
        for(int i=0;i<4;i++){
            laneCards[i].setVisibility(i<s.lanes?View.VISIBLE:View.GONE);
            if(i>=s.lanes)continue;
            int value=UpdateDownloadProgress.inTenths(s.got[i],s.length[i]);
            laneBars[i].setProgress(value);
            laneLabels[i].setText(String.format(java.util.Locale.ROOT,"%02d",i+1));
            laneStates[i].setText(s.status[i].startsWith("重试")||s.status[i].startsWith("重连")?"重连中":s.status[i].startsWith("失败")?"失败":UpdateDownloadProgress.label(value));
            laneCards[i].setContentDescription("线路 "+(i+1)+"，"+UpdateDownloadProgress.label(value)+"，"+s.status[i]);
            if(s.status[i].startsWith("重试")||s.status[i].startsWith("失败"))message.setText("线路 "+(i+1)+"："+s.status[i]);
        }
    }
    void failure(String reason,Runnable retry){
        message.setText(reason);if(transferMode!=null)transferMode.setText("下载未完成 · 可重试");
        if(progress!=null)progress.setIndeterminate(false);
        if(actionRow!=null)card.removeView(actionRow);
        actions("关闭",null,"重新连接",retry);
    }

    void actions(String secondary, Runnable cancel, String primary, Runnable accept) {
        LinearLayout row = Ui.row(host);
        actionRow=row;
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
