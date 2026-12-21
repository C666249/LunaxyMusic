package com.xingyu.music.qa;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.xingyu.music.MainActivity;
import com.xingyu.music.data.PlaybackSessionStore;
import com.xingyu.music.download.OfflineStore;
import com.xingyu.music.model.Song;
import com.xingyu.music.playback.PlaybackService;
import com.xingyu.music.ui.AppearanceSystem;
import com.xingyu.music.ui.LabLiquidGlassDrawable;
import com.xingyu.music.ui.NowPlayingActionsSheet;

import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

/** On-device QA in the disposable APK/emulator only. Playback is paused; songs and art are synthetic. */
public final class NowPlayingActionsInstrumentation extends Instrumentation {
    private interface Checked { void run() throws Exception; }
    private interface ViewMatch { boolean accepts(View view); }
    private static final String[] QUICK = {"收藏", "下一首播放", "加入播放列表", "添加到歌单", "下载到离线"};
    private static final String TITLE = "玻璃练习曲";
    private static final String ARTIST = "Lunaxy QA · 本地素材";
    private final StringBuilder report = new StringBuilder();
    private String mode;
    private boolean reduced;
    private MainActivity activity;
    private PlaybackService playback;
    private ViewGroup player;
    private ViewGroup modal;
    private Context app;
    private Song song;

    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        mode = args.getString("mode", "dark");
        reduced = "narrow".equals(mode);
        start();
    }

    @Override public void onStart() {
        Bundle out = new Bundle();
        try {
            app = getTargetContext();
            if (!("ranchu".equals(Build.HARDWARE) || "goldfish".equals(Build.HARDWARE))
                    || (app.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) == 0) {
                throw new AssertionError("Debug emulator required");
            }
            fixtures();
            phase("starting activity");
            // The player backdrop can keep the UI queue busy, so don't wait for a global idle.
            ActivityMonitor monitor = addMonitor(MainActivity.class.getName(), null, false);
            app.startActivity(new Intent(app, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            activity = (MainActivity) waitForMonitorWithTimeout(monitor, 22_000L);
            check("MainActivity reached foreground", activity != null);
            phase("activity monitor acquired");
            long stop = SystemClock.uptimeMillis() + 15_000L;
            while (SystemClock.uptimeMillis() < stop && playback == null) {
                ui(() -> {
                    PlaybackService service = (PlaybackService) field(activity, "playback");
                    if (service != null && service.currentSong() != null
                            && Boolean.TRUE.equals(field(activity, "libraryBootstrapReady"))) playback = service;
                });
                if (playback == null) SystemClock.sleep(90);
            }
            check("isolated session restored", playback != null && playback.currentSong().key().equals(song.key()));
            ui(() -> {
                check("correct theme", AppearanceSystem.isLight() == "light".equals(mode));
                invoke(activity, "openNowPlaying");
                player = (ViewGroup) field(activity, "playerOverlay");
                modal = (ViewGroup) field(activity, "modalOverlay");
            });
            SystemClock.sleep(1000);
            phase("opening real More menu");
            verifyAnchoredRoundTrip();
            NowPlayingActionsSheet sheet = open();
            phase("checking rail and native light mist");
            checkLayout(sheet, QUICK, false);
            ViewGroup toggle = (ViewGroup) desc(sheet, "切换常规与沉浸听歌模式");
            checkCapsule(toggle, false);
            screenshot("01-normal.png");
            tap(toggle);
            SystemClock.sleep(620);
            checkCapsule(toggle, true);
            verifyClearToast("已开启沉浸模式");
            screenshot("02-immersive.png");
            tap(toggle);
            SystemClock.sleep(620);
            checkCapsule(toggle, false);
            pressBack();
            final boolean[] closed = {false};
            final long backDeadline = SystemClock.uptimeMillis() + 1600L;
            do {
                ui(() -> closed[0] = player.isShown() && !modal.isShown());
                if (!closed[0]) SystemClock.sleep(70);
            } while (!closed[0] && SystemClock.uptimeMillis() < backDeadline);
            ui(() -> check("Android Back leaves full player present (player="+player.isShown()+", modal="+modal.isShown()+", children="+modal.getChildCount()+")", player.isShown() && !modal.isShown() && modal.getChildCount()==0));

            phase("checking original callbacks");
            checkImmersiveBudget();
            checkFavorite();
            checkCallback("歌词显示设置", "歌词高亮");
            checkCallback("定时关闭", "定时关闭");
            checkQueue();
            checkOfflineVariant();
            verifyQueueToast();
            phase("checking independent Night Window glass");
            verifyNightWindow();
            out.putString("stream", report + "PLAYING_ACTIONS_PASS mode=" + mode + "\n");
            finish(Activity.RESULT_OK, out);
        } catch (Throwable e) {
            StringWriter trace = new StringWriter();
            e.printStackTrace(new PrintWriter(trace));
            try { screenshot("failure.png"); } catch (Throwable ignored) { }
            out.putString("stream", report + "PLAYING_ACTIONS_FAILED " + trace + "\n");
            finish(Activity.RESULT_CANCELED, out);
        }
    }

    private void fixtures() throws Exception {
        app.getSharedPreferences("lunaxy_onboarding", 0).edit()
                .putBoolean("first_run_guide_v1_done", true).commit();
        var coach = app.getSharedPreferences("lunaxy_context_coach_v1", 0).edit();
        for (Field f : MainActivity.class.getDeclaredFields()) {
            if (f.getName().startsWith("COACH_") && f.getType() == String.class) {
                f.setAccessible(true);
                coach.putBoolean((String) f.get(null), true);
            }
        }
        coach.commit();
        app.getSharedPreferences(AppearanceSystem.PREFS, 0).edit()
                .putInt(AppearanceSystem.KEY_MODE, "light".equals(mode) ? AppearanceSystem.MODE_MOONLIGHT
                        : AppearanceSystem.MODE_DEEP)
                .putBoolean(AppearanceSystem.KEY_REDUCE_MOTION, reduced)
                .putBoolean(AppearanceSystem.KEY_REDUCE_TRANSPARENCY, false).commit();
        app.getSharedPreferences(PlaybackService.LISTENING_MODE_PREFS, 0).edit()
                .putBoolean("enabled", false).putInt("timeout_seconds", 5).commit();

        Bitmap art = Bitmap.createBitmap(440, 440, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(art);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setShader(new LinearGradient(0, 0, 440, 440,
                new int[]{0xff10354d, 0xff374677, 0xffb37788}, null, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, 440, 440, paint);
        paint.setShader(null);
        paint.setColor(0x7de1bfd7); canvas.drawCircle(305, 144, 79, paint);
        paint.setColor(0x8963a2b5); canvas.drawCircle(195, 210, 107, paint);
        paint.setColor(Color.WHITE); paint.setTextSize(30); canvas.drawText("GLASS STUDIES", 28, 360, paint);
        File artFile = new File(app.getFilesDir(), "actions-qa-cover.png");
        try (FileOutputStream file = new FileOutputStream(artFile)) {
            art.compress(Bitmap.CompressFormat.PNG, 100, file);
        }
        art.recycle();
        song = new Song("wy", "actions-qa", TITLE, ARTIST, "GLASS STUDIES",
                artFile.toURI().toString().replace("file:/", "file:///"), 180_000L);
        check("synthetic paused fixture", new PlaybackSessionStore(app).save(List.of(song), 0, 14_000, 180_000, true));
    }


    private void verifyAnchoredRoundTrip() throws Exception {
        final View[] anchors = {null, null};
        final int[][] positions = new int[2][2];
        ui(() -> {
            anchors[0] = (View) field(activity, "artworkFlip");
            anchors[1] = named(player, TITLE);
            for(int i=0;i<anchors.length;i++) {
                check("player anchor visible", anchors[i] != null && anchors[i].isShown());
                anchors[i].getLocationOnScreen(positions[i]);
            }
        });
        tap(desc(player, "正在播放：更多操作"));
        SystemClock.sleep(85);
        ui(() -> {
            View shell = modal.getChildAt(0);
            check("sheet uses translation, no scaling of playback or glass", shell != null
                    && shell.getScaleX() == 1f && shell.getScaleY() == 1f);
            equalAnchors(anchors,positions);
        });
        SystemClock.sleep(460);
        final boolean[] observedDown = {false};
        final boolean[] exited = {false};
        ui(() -> {
            equalAnchors(anchors,positions);
            final View shell = modal.getChildAt(0);
            final android.view.ViewTreeObserver observer = player.getViewTreeObserver();
            observer.addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
                @Override public boolean onPreDraw() {
                    if (shell.getParent() != modal || !modal.isShown()) {
                        exited[0] = true;
                        if (observer.isAlive()) observer.removeOnPreDrawListener(this);
                    } else if (shell.getTranslationY() > 1f && shell.getTranslationY() < shell.getHeight()*.97f) {
                        observedDown[0] = true;
                    }
                    return true;
                }
            });
            invoke(activity,"handleBackNavigation");
            check("back owns animated dismissal", modal.isShown() && field(shell,"slide") != null);
        });
        long deadline = SystemClock.uptimeMillis()+4000;
        while (!exited[0] && SystemClock.uptimeMillis()<deadline) {
            SystemClock.sleep(30);
            ui(() -> equalAnchors(anchors,positions));
        }
        if (!reduced) ui(() -> check("panel slides down before it is removed", observedDown[0]));
        ui(() -> {
            check("overlay is removed after the exit settles", !modal.isShown());
            equalAnchors(anchors,positions);
        });
    }

    private void equalAnchors(View[] anchors,int[][] previous) {
        for(int i=0;i<anchors.length;i++) {
            int[] xy = new int[2];
            anchors[i].getLocationOnScreen(xy);
            check("artwork/text anchor stable", java.util.Arrays.equals(xy,previous[i]));
        }
    }

    private void verifyClearToast(String prefix) throws Exception {
        ui(() -> {
            android.widget.TextView bar = (android.widget.TextView) field(activity, "snackbar");
            check("real top playback-mode feedback", bar.isShown() && bar.getText().toString().startsWith(prefix));
            check("clear optical glass, not opaque fill", bar.getBackground() instanceof LabLiquidGlassDrawable);
            float[] preset = (float[]) field(bar.getBackground(), "localPreset");
            check("clear compact material with no frost", preset != null && preset[15] == 0f && preset[5] < .06f);
            View host=(View) bar.getParent();
            int[] at=new int[2],root=new int[2];
            bar.getLocationOnScreen(at);host.getLocationOnScreen(root);
            check("toast fits text instead of stretching across the screen",
                  bar.getLayoutParams().width==android.view.ViewGroup.LayoutParams.WRAP_CONTENT
                    && bar.getWidth()>0 && bar.getWidth()< host.getWidth()*.86f);
            check("toast centered at top", Math.abs(at[0]+bar.getWidth()*.5f-root[0]-host.getWidth()*.5f)<3f
                    && at[1]-root[1]<host.getHeight()*.17f);
        });
    }

    private void verifyNightWindow() throws Exception {
        waitSheetClosed("queue fully closed before studio");
        LabLiquidGlassDrawable.Surface mini=LabLiquidGlassDrawable.Surface.MINI_PLAYER;
        LabLiquidGlassDrawable.Surface nav=LabLiquidGlassDrawable.Surface.NAVIGATION;
        LabLiquidGlassDrawable.Surface cards=LabLiquidGlassDrawable.Surface.RECOMMENDATIONS;
        final float[][] before=new float[2][LabLiquidGlassDrawable.KEYS.length];
        ui(() -> {
            for(int i=0;i<LabLiquidGlassDrawable.KEYS.length;i++){
                before[0][i]=LabLiquidGlassDrawable.option(app,nav,i);
                before[1][i]=LabLiquidGlassDrawable.option(app,cards,i);
            }
            invoke(activity,"showLabGlassStudio");
        });
        waitModalText("液态玻璃调控室");
        View preset=named(modal,"夜窗玻璃");
        check("new preset is in the real studio",preset!=null);
        ui(() -> ((android.widget.HorizontalScrollView)preset.getParent().getParent()).fullScroll(View.FOCUS_RIGHT));
        SystemClock.sleep(330);
        click(preset);
        SystemClock.sleep(450);
        ui(() -> {
            float[] values=LabLiquidGlassDrawable.presetValues(7);
            check("studio shows Night Window material notes",named(modal,"背景轻雾，细亮上沿，保留场景的冷暖")!=null);
            check("night window: directional rim, moderate frost, and little dye",
                values[8]==270f && values[9]<.25f && values[6]<1.5f && values[5]<.1f && values[15]>=5f && values[15]<=9f);
            for(int i=0;i<values.length;i++){
                check("selected surface receives preset "+i, LabLiquidGlassDrawable.option(app,mini,i)==values[i]);
                check("other surfaces remain untouched "+i, LabLiquidGlassDrawable.option(app,nav,i)==before[0][i]
                    &&LabLiquidGlassDrawable.option(app,cards,i)==before[1][i]);
            }
        });
        screenshot("06-night-window-studio.png");
        pressBack();
    }

    private void verifyQueueToast() throws Exception {
        ui(() -> invoke(activity, "showPlaybackQueue"));
        boolean[] settled={false};
        long till=SystemClock.uptimeMillis()+4200;
        do {
            ui(() -> {
                View root=modal.getChildAt(0);
                settled[0]=root!=null && root.isShown() && Math.abs(root.getTranslationY())<.5f
                        && modal.getAlpha()>=.995f && named(modal,"播放列表")!=null;
            });
            if (!settled[0]) SystemClock.sleep(50);
        } while (!settled[0] && SystemClock.uptimeMillis()<till);
        check("queue entered and auxiliary hit target settled",settled[0]);
        final int[] playbackMode={-1};
        ui(() -> playbackMode[0]=playback.getPlayMode());
        View modeControl = desc(modal, "顺序播放");
        if (modeControl == null) modeControl = desc(modal, "列表循环");
        if (modeControl == null) modeControl = desc(modal, "单曲循环");
        if (modeControl == null) modeControl = desc(modal, "随机播放");
        final View target=modeControl;
        boolean[] inkInMotion={false};
        android.view.ViewTreeObserver.OnPreDrawListener probe=()->{
            try {
                float ink=((Number)field(target,"visibleInk")).floatValue();
                inkInMotion[0]|=ink>0f&&ink<.96f;
                return true;
            } catch (Exception e) { throw new AssertionError(e); }
        };
        ui(() -> {
            check("no resting circle or gray background",target instanceof com.xingyu.music.ui.QueueModeInkView
                    && target.getBackground()==null && target.getWidth()>=48*activity.getResources().getDisplayMetrics().density-1);
            target.getViewTreeObserver().addOnPreDrawListener(probe);
        });
        tap(target);
        final boolean[] visible={false};
        till=SystemClock.uptimeMillis()+2250;
        do {
            ui(() -> {
                View toast=(View) field(activity,"snackbar");
                visible[0]=playback.getPlayMode()!=playbackMode[0] && toast.isShown()
                           && toast.getBackground() instanceof LabLiquidGlassDrawable && toast.getAlpha()>.25f;
            });
            if(!visible[0]) SystemClock.sleep(35);
        } while(!visible[0] && SystemClock.uptimeMillis()<till);
        check("queue tap changes the playback mode and displays clear feedback before timeout",visible[0]);
        verifyClearToast("");
        SystemClock.sleep(420);
        ui(() -> {
            target.getViewTreeObserver().removeOnPreDrawListener(probe);
            check("real partial stroke appears under normal motion only", reduced ? !inkInMotion[0] : inkInMotion[0]);
            check("stroke arrived at full length", Math.abs(((Number)field(target,"visibleInk")).floatValue()-1f)<.03f);
        });
        screenshot("04-clear-queue-toast.png");
        pressBack();
    }

    private NowPlayingActionsSheet open() throws Exception {
        tap(desc(player, "正在播放：更多操作"));
        final NowPlayingActionsSheet[] settled = {null};
        long deadline = SystemClock.uptimeMillis()+4000L;
        do {
            ui(() -> {
                NowPlayingActionsSheet sheet = (NowPlayingActionsSheet) find(modal, v -> v instanceof NowPlayingActionsSheet);
                if (sheet != null && sheet.isShown() && sheet.getParent() instanceof View shell
                        && Math.abs(shell.getTranslationY()) < .5f && modal.getAlpha() >= .995f) settled[0]=sheet;
            });
            if (settled[0]==null) SystemClock.sleep(50);
        } while (settled[0]==null && SystemClock.uptimeMillis()<deadline);
        check("production More action opens and settles the new sheet", settled[0] != null);
        return settled[0];
    }

    private void checkLayout(NowPlayingActionsSheet sheet, String[] labels, boolean offline) throws Exception {
        ui(() -> {
            check("same native light-mist material", sheet.getBackground() instanceof LabLiquidGlassDrawable
                    && ((Float) field(sheet.getBackground(), "radiusDp")) == 24f);
            check("title / performer retain real track identity", named(sheet, TITLE) != null && named(sheet, ARTIST) != null);
            int rowY = -1, previous = -1;
            for (String action : labels) {
                View target = desc(sheet, action);
                Rect bounds = visible(target);
                check("flat shortcut with short label: " + action, target instanceof ViewGroup
                        && target.getBackground() instanceof RippleDrawable
                        && ((RippleDrawable) target.getBackground()).getNumberOfLayers() == 1);
                check("on-screen aligned target: " + action, bounds != null && bounds.centerX() > previous
                        && (rowY < 0 || bounds.centerY() == rowY));
                previous = bounds.centerX();
                rowY = bounds.centerY();
            }
            int base = rowY;
            List<String> list = new ArrayList<>(List.of("切换全览模式", "歌词显示设置", "定时关闭",
                    "开启桌面歌词"));
            if (offline) list.add("从离线库移除");
            list.add("沉浸等待时间，5 秒");
            for (String action : list) {
                View target = desc(sheet, action);
                check("flat secondary action: " + action, target instanceof ViewGroup
                        && target.getBackground() instanceof RippleDrawable
                        && ((RippleDrawable) target.getBackground()).getNumberOfLayers() == 1);
                Rect bounds = new Rect();
                target.getDrawingRect(bounds);
                sheet.offsetDescendantRectToMyCoords(target, bounds);
                Rect root = visible(sheet);
                check("vertical actions kept in order: " + action, root != null && bounds.centerY() + root.top > base);
                base = bounds.centerY() + root.top;
            }
            Rect sheetRect = visible(sheet), modalRect = visible(modal);
            check("sheet within viewport", sheetRect != null && modalRect != null
                    && sheetRect.left >= modalRect.left && sheetRect.right <= modalRect.right
                    && sheetRect.top >= modalRect.top && sheetRect.bottom <= modalRect.bottom);
        });
    }

    private void checkCapsule(ViewGroup toggle, boolean immersive) throws Exception {
        ui(() -> {
            View thumb = toggle.getChildAt(0);
            check("contrasting white capsule track", toggle.getBackground() instanceof GradientDrawable
                    && ((GradientDrawable) toggle.getBackground()).getColor().getDefaultColor() != Color.WHITE);
            check("white selected capsule, immersive=" + immersive,
                    ((GradientDrawable) thumb.getBackground()).getColor().getDefaultColor() == Color.WHITE);
            check("mode really changed, immersive=" + immersive,
                    (thumb.getTranslationX() > 0f) == immersive && playback.isImmersiveMode() == immersive);
            View selected = toggle.getChildAt(immersive ? 2 : 1);
            check("selected outline matches white pill", ((Integer) field(selected, "color")) == 0xff182332);
        });
    }

    private void checkImmersiveBudget() throws Exception {
        NowPlayingActionsSheet sheet = open();
        click(desc(sheet, "沉浸等待时间，5 秒"));
        waitModalText("沉浸模式等待时间");
        check("budget opens existing picker", named(modal, "沉浸模式等待时间") != null);
        click(named(modal, "10 秒"));
        check("budget action writes existing preference", app.getSharedPreferences(PlaybackService.LISTENING_MODE_PREFS, 0)
                .getInt("timeout_seconds", -1) == 10);
        app.getSharedPreferences(PlaybackService.LISTENING_MODE_PREFS, 0).edit().putInt("timeout_seconds", 5).commit();
        ui(() -> playback.setImmersiveTimeoutSeconds(5));
    }

    private void checkFavorite() throws Exception {
        NowPlayingActionsSheet sheet = open();
        tap(desc(sheet, "收藏"));
        SystemClock.sleep(360);
        ui(() -> check("same More instance stays open and reads saved state",
                sheet.isShown() && find(modal, v -> v==sheet)!=null && desc(sheet, "取消收藏")!=null && named(sheet, "已收藏")!=null));
        verifyClearToast("已收藏");
        screenshot("05-clear-centered-favorite.png");
        pressBack();
        waitSheetClosed("back still closes the same More sheet");
        NowPlayingActionsSheet reopened = open();
        ui(() -> check("reopen retains actually saved favorite",desc(reopened,"取消收藏")!=null));
        tap(desc(reopened, "取消收藏"));
        SystemClock.sleep(360);
        ui(() -> check("unfavorite also keeps the sheet and updates the icon",reopened.isShown()&&desc(reopened,"收藏")!=null));
        verifyClearToast("已取消收藏");
        pressBack();
        waitSheetClosed("favorite reversal preserves back dismissal");
    }

    private void checkCallback(String action, String expected) throws Exception {
        NowPlayingActionsSheet sheet = open();
        click(desc(sheet, action));
        waitModalText(expected);
        check(action + " opens original destination", modal.isShown() && named(modal, expected) != null
                && find(modal, v -> v instanceof NowPlayingActionsSheet) == null);
        pressBack();
    }

    private void checkQueue() throws Exception {
        for (String action : new String[]{"下一首播放", "加入播放列表"}) {
            NowPlayingActionsSheet sheet = open();
            tap(desc(sheet, action));
            waitSheetClosed(action + " closes sheet");
            ui(() -> check(action + " retains the existing current song and unique queue",
                    !modal.isShown() && playback.currentSong().key().equals(song.key())
                            && playback.queueSnapshot().size() == 1));
        }
    }

    private void checkOfflineVariant() throws Exception {
        File wave = new File(app.getCacheDir(), "actions-qa.wav");
        int bytes = 8000 * 2 * 3;
        ByteBuffer header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
        header.put("RIFF".getBytes()).putInt(36 + bytes).put("WAVEfmt ".getBytes()).putInt(16)
                .putShort((short) 1).putShort((short) 1).putInt(8000).putInt(16000)
                .putShort((short) 2).putShort((short) 16).put("data".getBytes()).putInt(bytes);
        try (FileOutputStream stream = new FileOutputStream(wave)) {
            stream.write(header.array()); stream.write(new byte[bytes]);
        }
        new OfflineStore(app).putLocalCopy(song, wave, "audio/wav");
        NowPlayingActionsSheet sheet = open();
        checkLayout(sheet, new String[]{QUICK[0], QUICK[1], QUICK[2], QUICK[3]}, true);
        screenshot("03-offline.png");
        click(desc(sheet, "从离线库移除"));
        waitModalText("从离线库移除");
        check("destructive action still guarded by dedicated confirmation", named(modal, "从离线库移除") != null);
        pressBack();
        check("Back cancels deletion", new OfflineStore(app).get(song) != null);
    }

    private void waitSheetClosed(String label) throws Exception {
        final boolean[] closed = {false};
        long until = SystemClock.uptimeMillis()+3500;
        do {
            ui(() -> closed[0] = !modal.isShown());
            if (!closed[0]) SystemClock.sleep(50);
        } while (!closed[0] && SystemClock.uptimeMillis()<until);
        check(label,closed[0]);
    }

    private void waitModalText(String value) throws Exception {
        final boolean[] ready = {false};
        long until = SystemClock.uptimeMillis()+4000;
        do {
            ui(() -> ready[0] = named(modal,value) != null
                    && find(modal,v -> v instanceof NowPlayingActionsSheet) == null);
            if (!ready[0]) SystemClock.sleep(60);
        } while (!ready[0] && SystemClock.uptimeMillis()<until);
        check("destination shown before deadline: "+value, ready[0]);
    }

    private void pressBack() {
        sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);
        SystemClock.sleep(550);
    }

    private void click(View view) throws Exception {
        check("existing control found", view != null);
        ui(() -> check("existing callback click", view.performClick()));
    }

    private void tap(View view) throws Exception {
        Rect[] screen = {null};
        ui(() -> screen[0] = visible(view));
        check("touch target visible", screen[0] != null && !screen[0].isEmpty());
        long t = SystemClock.uptimeMillis();
        MotionEvent down = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, screen[0].centerX(), screen[0].centerY(), 0);
        MotionEvent up = MotionEvent.obtain(t, t + 45L, MotionEvent.ACTION_UP, screen[0].centerX(), screen[0].centerY(), 0);
        // Direct device injection does not wait for the player\u2019s continuously drawing backdrop.
        down.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
        up.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
        check("touch down delivered", getUiAutomation().injectInputEvent(down, true));
        check("touch up delivered", getUiAutomation().injectInputEvent(up, true));
        down.recycle(); up.recycle();
        SystemClock.sleep(75);
    }

    private void phase(String name) {
        Bundle phase = new Bundle();
        phase.putString("stream", "\nPLAYER_ACTIONS_PHASE " + mode + " " + name + "\n");
        sendStatus(1, phase);
    }

    private void screenshot(String path) throws Exception {
        Bitmap image = getUiAutomation().takeScreenshot();
        if (image == null) throw new AssertionError("No screenshot");
        try (FileOutputStream file = new FileOutputStream(new File(app.getFilesDir(), path))) {
            image.compress(Bitmap.CompressFormat.PNG, 100, file);
        }
        image.recycle();
    }

    private static View named(View root, String value) {
        return find(root, v -> v instanceof TextView tv && value.contentEquals(tv.getText()));
    }
    private static View desc(View root, String value) {
        return find(root, v -> v.getContentDescription() != null && value.contentEquals(v.getContentDescription()));
    }
    private static View find(View root, ViewMatch match) {
        if (root == null) return null;
        if (match.accepts(root)) return root;
        if (root instanceof ViewGroup parent) for (int i = 0; i < parent.getChildCount(); i++) {
            View result = find(parent.getChildAt(i), match);
            if (result != null) return result;
        }
        return null;
    }
    private static Rect visible(View view) {
        Rect rect = new Rect();
        return view != null && view.getGlobalVisibleRect(rect) ? rect : null;
    }
    private static Object field(Object object, String name) throws Exception {
        Field field = object.getClass().getDeclaredField(name);
        field.setAccessible(true); return field.get(object);
    }
    private static void invoke(Object object, String name) throws Exception {
        Method method = object.getClass().getDeclaredMethod(name);
        method.setAccessible(true); method.invoke(object);
    }
    private void ui(Checked action) throws Exception {
        Throwable[] fail = {null};
        runOnMainSync(() -> { try { action.run(); } catch (Throwable e) { fail[0] = e; } });
        if (fail[0] != null) throw new AssertionError(fail[0]);
    }
    private void check(String label, boolean ok) {
        if (!ok) throw new AssertionError(label);
        report.append("PASS ").append(label).append('\n');
    }
}
