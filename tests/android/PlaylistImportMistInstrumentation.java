package com.xingyu.music.qa;

import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckedTextView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import com.xingyu.music.MainActivity;
import com.xingyu.music.data.LibraryStore;
import com.xingyu.music.data.LunaxyPlaylistCodec;
import com.xingyu.music.model.ImportedPlaylist;
import com.xingyu.music.model.Song;
import com.xingyu.music.ui.LabLiquidGlassDrawable;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;

/** Test APK only: a local file fixture exercises real Android views and storage without any catalog requests. */
public final class PlaylistImportMistInstrumentation extends Instrumentation {
    private MainActivity main;
    private boolean isolated;
    private float[] updaterPreset;

    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        isolated = args != null && "1".equals(args.getString("isolated_emulator"));
        start();
    }

    @Override public void onStart() {
        Bundle output = new Bundle();
        try {
            require(isolated && (Build.HARDWARE.contains("ranchu") || Build.HARDWARE.contains("goldfish")),
                    "Only run on a disposable Android emulator");
            Context context = getTargetContext();
            context.getSharedPreferences("lunaxy_onboarding", Context.MODE_PRIVATE).edit()
                    .putBoolean("first_run_guide_v1_done", true).commit();
            ActivityMonitor monitor = addMonitor(MainActivity.class.getName(), null, false);
            context.startActivity(new Intent(context, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            main = (MainActivity) waitForMonitorWithTimeout(monitor, 60000L);
            require(main != null, "MainActivity did not launch");
            await(() -> Boolean.TRUE.equals(field(main, "startupComplete")) && field(main, "store") != null, "startup and library initialization");
            require(!Boolean.TRUE.equals(readFlag("REDUCED_TRANSPARENCY")), "Start with normal transparency");
            List<String> before = ui(this::snapshot);
            List<Song> songs = List.of(track("a", "Fixture One"), track("b", "Fixture Two"), track("c", "Fixture Three"));
            File sample = File.createTempFile("mist-fixture", ".lunaxy", context.getCacheDir());
            File bad = File.createTempFile("mist-invalid", ".lunaxy", context.getCacheDir());
            try {
                Files.write(sample.toPath(), LunaxyPlaylistCodec.encode(
                        new ImportedPlaylist("local:mist-fixture", "Mist Fixture", "local", songs)).getBytes(StandardCharsets.UTF_8));
                Files.write(bad.toPath(), "not a Lunaxy playlist".getBytes(StandardCharsets.UTF_8));
                ui(() -> {
                    LinearLayout update = new LinearLayout(main);
                    main.presentLabUpdatePanel(update);
                    updaterPreset = preset(update);
                    main.dismissLabUpdatePanel(update);
                    method("showImportDialog").invoke(main);
                    requireMist(text("导入歌单"));
                    click("音乐平台分享链接");
                    requireMist(text("导入平台歌单"));
                    click("取消");
                    return null;
                });
                await(() -> !overlay().isShown(), "close link input");
                ui(() -> {
                    TextView phase = (TextView) method("showPlaylistImportProgress", String.class)
                            .invoke(main, "正在识别网易云分享链接…");
                    requireMist(phase);
                    click("取消");
                    require(Boolean.FALSE.equals(method("finishPlaylistImportRead", TextView.class).invoke(main, phase)),
                            "Late completion resurrected canceled progress");
                    return null;
                });
                await(() -> !overlay().isShown(), "close progress");
                require(before.equals(ui(this::snapshot)), "Canceled resolution mutated storage");

                resolve(sample);
                await(() -> text("预览歌单") != null, "valid file preview");
                ui(() -> {
                    requireMist(text("预览歌单"));
                    require(text("已选 3 / 3") != null, "Preview defaults to all tracks");
                    require(before.equals(snapshot()), "Opening preview persisted a playlist");
                    click("取消");
                    return null;
                });
                await(() -> !overlay().isShown(), "cancel preview");
                require(before.equals(ui(this::snapshot)), "Canceling preview persisted a playlist");

                resolve(bad);
                await(() -> text("歌单文件导入失败") != null, "invalid file outcome");
                ui(() -> {
                    requireMist(text("歌单文件导入失败"));
                    require(before.equals(snapshot()), "Invalid file changed saved lists");
                    click("关闭");
                    return null;
                });

                resolve(sample);
                await(() -> text("预览歌单") != null && list(overlay()) != null
                        && list(overlay()).getChildCount() >= 3, "fully measured preview");
                screenshot(context, "mist-import-preview.png");
                ui(() -> {
                    ListView tracks = list(overlay());
                    View row = tracks.getChildAt(1);
                    require(row instanceof CheckedTextView && ((CheckedTextView) row).isChecked(), "Expected checked second row");
                    require(tracks.performItemClick(row, 1, 1), "Real song row handler did not run");
                    require(!((CheckedTextView) row).isChecked() && text("已选 2 / 3") != null, "Deselect did not update indication");
                    require(before.equals(snapshot()), "Deselect prematurely persisted selection");
                    click("确认导入");
                    return null;
                });
                await(() -> text("歌单已导入") != null, "successful import");
                screenshot(context, "mist-import-outcome.png");
                ui(() -> {
                    requireMist(text("歌单已导入"));
                    List<ImportedPlaylist> lists = ((LibraryStore) field(main, "store")).playlists();
                    List<ImportedPlaylist> added = new ArrayList<>();
                    for (ImportedPlaylist item : lists) if ("Mist Fixture".equals(item.name)) added.add(item);
                    require(added.size() == 1 && added.get(0).songs.size() == 2, "Expected one new playlist with only picked tracks");
                    require("Fixture One".equals(added.get(0).songs.get(0).title)
                            && "Fixture Three".equals(added.get(0).songs.get(1).title), "Wrong selected order");
                    ArrayList<String> remaining = new ArrayList<>(snapshot());
                    remaining.remove(0);
                    require(before.equals(remaining), "Existing library list or track order changed");
                    click("完成");
                    return null;
                });
            } finally {
                sample.delete();
                bad.delete();
            }
            output.putString("mist_import", "SHARED_UPDATER_PRESET_AND_REAL_FILE_PREVIEW_CANCEL_FAILURE_SELECTION_PERSISTENCE");
            finish(-1, output);
        } catch (Throwable error) {
            output.putString("error", android.util.Log.getStackTraceString(error));
            finish(1, output);
        }
    }

    private void resolve(File source) throws Exception {
        ui(() -> { method("readPlaylistBundle", Uri.class).invoke(main, Uri.fromFile(source)); return null; });
    }
    private boolean readFlag(String key) throws Exception {
        return (boolean) staticField(Class.forName("com.xingyu.music.ui.Ui"), key);
    }
    private View overlay() throws Exception { return (View) field(main, "modalOverlay"); }
    private TextView text(String wanted) throws Exception { return text(overlay(), wanted); }
    private static TextView text(View node, String wanted) {
        if (node instanceof TextView value && wanted.contentEquals(value.getText())) return value;
        if (node instanceof ViewGroup container)
            for (int i = 0; i < container.getChildCount(); i++) {
                TextView found = text(container.getChildAt(i), wanted);
                if (found != null) return found;
            }
        return null;
    }
    private static ListView list(View node) {
        if (node instanceof ListView value) return value;
        if (node instanceof ViewGroup container)
            for (int i = 0; i < container.getChildCount(); i++) {
                ListView found = list(container.getChildAt(i));
                if (found != null) return found;
            }
        return null;
    }
    private void click(String title) throws Exception {
        TextView button = text(title);
        require(button != null && button.performClick(), "Missing actionable view: " + title);
    }
    private static float[] preset(View view) throws Exception {
        require(view.getBackground() instanceof LabLiquidGlassDrawable, "No optical glass drawable");
        return (float[]) field(view.getBackground(), "localPreset");
    }
    private void requireMist(View content) throws Exception {
        require(content != null, "Missing required panel content");
        View item = content;
        while (item != null && item != overlay()) {
            if (item.getBackground() instanceof LabLiquidGlassDrawable) {
                require(Arrays.equals(updaterPreset, preset(item)), "Panel preset differs from Check for Updates");
                return;
            }
            item = item.getParent() instanceof View parent ? parent : null;
        }
        throw new AssertionError("No native mist panel ancestor");
    }
    private List<String> snapshot() throws Exception {
        List<String> result = new ArrayList<>();
        for (ImportedPlaylist p : ((LibraryStore) field(main, "store")).playlists()) result.add(p.toJson().toString());
        return result;
    }
    private Method method(String name, Class<?>... types) throws Exception {
        Method result = MainActivity.class.getDeclaredMethod(name, types);
        result.setAccessible(true);
        return result;
    }
    private static Object field(Object target, String name) throws Exception {
        Field value = target.getClass().getDeclaredField(name);
        value.setAccessible(true);
        return value.get(target);
    }
    private static Object staticField(Class<?> type, String name) throws Exception {
        Field value = type.getDeclaredField(name); value.setAccessible(true); return value.get(null);
    }
    private <T> T ui(Callable<T> call) throws Exception {
        AtomicReference<T> value = new AtomicReference<>();
        AtomicReference<Throwable> error = new AtomicReference<>();
        runOnMainSync(() -> { try { value.set(call.call()); } catch (Throwable problem) { error.set(problem); } });
        if (error.get() != null) throw new AssertionError("Android UI assertion failed", error.get());
        return value.get();
    }
    private void await(Callable<Boolean> condition, String stage) throws Exception {
        long stop = SystemClock.uptimeMillis() + 15000L;
        do {
            if (Boolean.TRUE.equals(ui(condition))) return;
            SystemClock.sleep(45L);
        } while (SystemClock.uptimeMillis() < stop);
        throw new AssertionError("Timed out in " + stage);
    }
    private void screenshot(Context context, String name) throws Exception {
        SystemClock.sleep(460L);
        Bitmap shot = getUiAutomation().takeScreenshot();
        require(shot != null, "Emulator could not capture screenshot");
        try (FileOutputStream out = context.openFileOutput(name, Context.MODE_PRIVATE)) {
            require(shot.compress(Bitmap.CompressFormat.PNG, 100, out), "Screenshot could not be written");
        } finally { shot.recycle(); }
    }
    private static Song track(String id, String name) {
        return new Song("wy", "mist-" + id, name, "Local test fixture", "", "", 90000);
    }
    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
