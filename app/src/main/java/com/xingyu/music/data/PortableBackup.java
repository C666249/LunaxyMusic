package com.xingyu.music.data;

import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.net.Uri;
import android.os.Environment;
import android.util.AtomicFile;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.zip.*;

/** The backup format is shared by Stable, Beta, and Lab. All destinations are app-owned. */
public final class PortableBackup {
    private static final long LIMIT = 8L * 1024 * 1024 * 1024;
    private static final long METADATA_LIMIT = 64L * 1024 * 1024;
    private static final String METADATA = "lunaxy-backup.json";
    private static final String OFFLINE = "lunaxy_offline_store_v1";
    private static final String PROFILE_DB = "xingyu_personalization_v2.db";
    private static final String CHAT_DB = "lunaxy_agent_conversations_v97.db";
    private static final List<String> DATABASES = Arrays.asList(PROFILE_DB, CHAT_DB);
    private static final List<String> PREFS = Arrays.asList(
            "xingyu_library_v3", "xingyu_recommend_v2", "source_health_v8",
            "lunaxy_track_routes_v1", "lunaxy_track_variants_v1", "lunaxy_search_perf_v2",
            "lunaxy_download_routes_v1", "lunaxy_download_discovery_v1", "lunaxy_download_plans_v2",
            "lunaxy_download_plan_state_v2", "lunaxy_download_state_v1", OFFLINE,
            "xingyu_playback_state", "lunaxy_playback_session_v1", "xingyu_ui_settings",
            "lunaxy_starfield_v1", "lab_glass_optics_v3", "lunaxy_desktop_lyric_v1",
            "lunaxy_listening_mode_v120", "lunaxy_agent_taste_memory_v96", "MainActivity",
            "lunaxy_v97_radio", "lunaxy_private_radio_snapshot_v981", "lunaxy_v97_track_similarity",
            "xingyu_lyric_match_v20", "private_radio_visual_preferences");

    private PortableBackup() {}

    public static synchronized void exportTo(Context context, Uri destination) throws Exception {
        File work = Files.createTempDirectory(context.getCacheDir().toPath(), "portable-export-").toFile();
        try (OutputStream document = context.getContentResolver().openOutputStream(destination, "wt")) {
            if (document == null) throw new IOException("无法写入所选位置");
            try (ZipOutputStream archive = new ZipOutputStream(new BufferedOutputStream(document))) {
                JSONObject prefs = capturePreferences(context);
                JSONObject offline = prefs.optJSONObject(OFFLINE);
                if (offline != null) exportAudio(context, archive, offline);
                for (String name : DATABASES) {
                    File live = context.getDatabasePath(name);
                    if (!live.isFile()) continue;
                    File copy = new File(work, name);
                    snapshotDatabase(live, copy);
                    addFile(archive, "db/" + name, copy);
                }
                File wallpaper = new File(context.getFilesDir(), "player-wallpaper.png");
                if (wallpaper.isFile()) addFile(archive, "files/player-wallpaper.png", wallpaper);
                File plans = new File(context.getFilesDir(), "download_plans_v2");
                File[] planFiles = plans.listFiles(File::isFile);
                if (planFiles != null) for (File file : planFiles) {
                    String entry = "plans/" + file.getName();
                    if (entry.matches("plans/plan-[a-zA-Z0-9._-]+\\.json")) addFile(archive, entry, file);
                }
                archive.putNextEntry(new ZipEntry(METADATA));
                archive.write(new JSONObject().put("format", "lunaxy-portable")
                        .put("version", 1).put("preferences", prefs).toString().getBytes(StandardCharsets.UTF_8));
                archive.closeEntry();
            }
        } finally {
            deleteTree(work);
        }
    }

    public static synchronized void stage(Context context, Uri origin) throws Exception {
        File root = context.getNoBackupFilesDir();
        File target = new File(root, "portable-pending");
        if (target.exists()) throw new IOException("已有待恢复的备份，请重新打开应用");
        File work = Files.createTempDirectory(root.toPath(), "portable-import-").toFile();
        boolean ready = false;
        try (InputStream document = context.getContentResolver().openInputStream(origin)) {
            if (document == null) throw new IOException("无法读取备份");
            Set<String> seen = new HashSet<>();
            long total = 0;
            try (ZipInputStream archive = new ZipInputStream(new BufferedInputStream(document))) {
                for (ZipEntry entry; (entry = archive.getNextEntry()) != null;) {
                    String name = entry.getName();
                    assertEntry(name);
                    if (entry.isDirectory() || !seen.add(name) || seen.size() > 30000)
                        throw new IOException("备份项目异常");
                    File file = new File(work, name);
                    ensureDirectory(file.getParentFile());
                    long cap = Math.min(LIMIT - total, name.startsWith("audio/") ? LIMIT : METADATA_LIMIT);
                    try (FileOutputStream out = new FileOutputStream(file)) {
                        total += copy(archive, out, cap);
                        out.getFD().sync();
                    }
                    if (name.startsWith("db/")) validateDatabase(file);
                    archive.closeEntry();
                }
            }
            JSONObject metadata = readMetadata(work);
            validatePreferences(metadata.getJSONObject("preferences"), work);
            if (!work.renameTo(target)) throw new IOException("无法暂存备份");
            ready = true;
        } finally {
            if (!ready) deleteTree(work);
        }
    }

    /** Runs before any store is opened. The journal can replay the same validated snapshot after interruption. */
    public static synchronized void applyPending(Context context) {
        File pending = new File(context.getNoBackupFilesDir(), "portable-pending");
        if (!pending.isDirectory()) return;
        File rollback = new File(pending, "rollback");
        Map<String, File> files = restoreFiles(context, pending);
        try {
            JSONObject preferences = readMetadata(pending).getJSONObject("preferences");
            prepareRollback(context, rollback, files, preferences);
            for (Map.Entry<String, File> file : files.entrySet()) {
                checkpointIfDatabase(file.getKey(), file.getValue());
                installFile(new File(pending, file.getKey()), file.getValue());
            }
            remapAudio(context, preferences.optJSONObject(OFFLINE));
            applyPreferences(context, preferences);
            finishRestore(context, pending, "应用数据已恢复");
        } catch (Exception failure) {
            android.util.Log.e("LunaxyBackup", "Restore failed", failure);
            try {
                if (new File(rollback, "ready").isFile()) {
                    for (Map.Entry<String, File> file : files.entrySet()) {
                        File previous = new File(rollback, file.getKey());
                        checkpointIfDatabase(file.getKey(), file.getValue());
                        if (previous.isFile()) installFile(previous, file.getValue());
                        else Files.deleteIfExists(file.getValue().toPath());
                    }
                    File preferences = new File(rollback, METADATA);
                    applyPreferences(context, new JSONObject(new String(Files.readAllBytes(preferences.toPath()),
                            StandardCharsets.UTF_8)));
                }
                finishRestore(context, pending, "备份恢复失败，已保留原数据");
            } catch (Exception rollbackError) {
                rollbackError.addSuppressed(failure);
                throw new IllegalStateException("备份恢复中断，请检查剩余空间后重新打开 Lunaxy", rollbackError);
            }
        }
    }

    public static String consumeRestoreStatus(Context context) {
        SharedPreferences settings = context.getSharedPreferences("portable_restore_status", Context.MODE_PRIVATE);
        String status = settings.getString("message", "");
        if (!status.isEmpty()) settings.edit().remove("message").apply();
        return status;
    }

    private static void finishRestore(Context context, File pending, String message) throws IOException {
        File completed = new File(context.getNoBackupFilesDir(), "portable-dispose-" + UUID.randomUUID());
        if (!pending.renameTo(completed)) throw new IOException("无法确认备份处理完成");
        context.getSharedPreferences("portable_restore_status", Context.MODE_PRIVATE).edit()
                .putString("message", message).apply();
        new Thread(() -> deleteTree(completed), "Lunaxy-Backup-Cleanup").start();
    }

    private static Map<String, File> restoreFiles(Context context, File pending) {
        Map<String, File> files = new LinkedHashMap<>();
        for (String name : DATABASES)
            if (new File(pending, "db/" + name).isFile()) files.put("db/" + name, context.getDatabasePath(name));
        if (new File(pending, "files/player-wallpaper.png").isFile())
            files.put("files/player-wallpaper.png", new File(context.getFilesDir(), "player-wallpaper.png"));
        addRestoreFiles(files, pending, "plans", new File(context.getFilesDir(), "download_plans_v2"));
        addRestoreFiles(files, pending, "audio", new File(context.getFilesDir(), "portable-audio"));
        return files;
    }

    private static void addRestoreFiles(Map<String, File> files, File pending, String prefix, File destination) {
        File[] staged = new File(pending, prefix).listFiles(File::isFile);
        if (staged != null) for (File asset : staged)
            files.put(prefix + "/" + asset.getName(), new File(destination, asset.getName()));
    }

    private static void prepareRollback(Context context, File rollback, Map<String, File> files,
                                        JSONObject incomingPreferences) throws Exception {
        File ready = new File(rollback, "ready");
        if (ready.isFile()) return;
        deleteTree(rollback);
        ensureDirectory(rollback);
        JSONObject saved = capturePreferences(context);
        JSONObject selected = new JSONObject();
        for (Iterator<String> groups = incomingPreferences.keys(); groups.hasNext();) {
            String group = groups.next();
            selected.put(group, saved.has(group) ? saved.getJSONObject(group) : new JSONObject());
        }
        for (Map.Entry<String, File> file : files.entrySet()) {
            if (!file.getValue().isFile()) continue;
            File prior = new File(rollback, file.getKey());
            ensureDirectory(prior.getParentFile());
            if (file.getKey().startsWith("db/")) snapshotDatabase(file.getValue(), prior);
            else {
                try { Files.createLink(prior.toPath(), file.getValue().toPath()); }
                catch (IOException | UnsupportedOperationException error) { installFile(file.getValue(), prior); }
            }
        }
        syncBytes(new File(rollback, METADATA), selected.toString().getBytes(StandardCharsets.UTF_8));
        syncBytes(ready, new byte[]{1});
    }

    private static void syncBytes(File file, byte[] bytes) throws IOException {
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(bytes);
            out.getFD().sync();
        }
    }

    private static void checkpointIfDatabase(String path, File target) throws IOException {
        if (!path.startsWith("db/") || !target.isFile()) return;
        try (SQLiteDatabase db = SQLiteDatabase.openDatabase(target.getPath(), null, SQLiteDatabase.OPEN_READWRITE);
             Cursor checkpoint = db.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null)) {
            if (checkpoint.moveToFirst() && checkpoint.getInt(0) != 0)
                throw new IOException("旧数据库仍在使用中");
        }
    }

    private static void snapshotDatabase(File source, File target) throws Exception {
        try (SQLiteDatabase db = SQLiteDatabase.openDatabase(source.getPath(), null, SQLiteDatabase.OPEN_READWRITE)) {
            // VACUUM INTO reads a coherent snapshot even when the source uses WAL.
            try {
                db.execSQL("VACUUM INTO ?", new Object[]{target.getPath()});
                return;
            } catch (android.database.sqlite.SQLiteException unavailable) {
                if (target.exists() && !target.delete()) throw unavailable;
            }
            try (SQLiteDatabase copy = SQLiteDatabase.openOrCreateDatabase(target, null)) {
                db.beginTransactionNonExclusive();
                copy.beginTransaction();
                try (Cursor schema = db.rawQuery("SELECT type,name,sql FROM sqlite_master WHERE sql IS NOT NULL "
                        + "AND name NOT LIKE 'sqlite_%' ORDER BY type='table' DESC", null)) {
                    while (schema.moveToNext()) {
                        String type = schema.getString(0), name = schema.getString(1);
                        if (name.equals("android_metadata") || (!type.equals("table") && !type.equals("index"))) continue;
                        copy.execSQL(schema.getString(2));
                        if (!type.equals("table")) continue;
                        if (!name.matches("[a-z_]+")) throw new IOException("未知数据表");
                        try (Cursor rows = db.rawQuery("SELECT * FROM " + name, null)) {
                            while (rows.moveToNext()) {
                                ContentValues values = new ContentValues();
                                for (int i = 0; i < rows.getColumnCount(); i++) putValue(values, rows, i);
                                copy.insertOrThrow(name, null, values);
                            }
                        }
                    }
                    copy.setVersion(db.getVersion());
                    copy.setTransactionSuccessful();
                    db.setTransactionSuccessful();
                } finally {
                    try { copy.endTransaction(); } finally { db.endTransaction(); }
                }
            }
        }
    }

    private static void putValue(ContentValues out, Cursor row, int i) {
        String name = row.getColumnName(i);
        switch (row.getType(i)) {
            case Cursor.FIELD_TYPE_NULL -> out.putNull(name);
            case Cursor.FIELD_TYPE_BLOB -> out.put(name, row.getBlob(i));
            case Cursor.FIELD_TYPE_INTEGER -> out.put(name, row.getLong(i));
            case Cursor.FIELD_TYPE_FLOAT -> out.put(name, row.getDouble(i));
            default -> out.put(name, row.getString(i));
        }
    }

    private static JSONObject capturePreferences(Context context) throws Exception {
        JSONObject result = new JSONObject();
        for (String store : PREFS) {
            JSONObject values = new JSONObject();
            for (Map.Entry<String, ?> entry : context.getSharedPreferences(store, Context.MODE_PRIVATE).getAll().entrySet()) {
                Object value = entry.getValue();
                if (value instanceof Set<?>) value = new JSONArray((Set<?>) value);
                String type = value instanceof JSONArray ? "Set" : value.getClass().getSimpleName();
                values.put(entry.getKey(), new JSONObject().put("type", type).put("value", value));
            }
            if (values.length() > 0) result.put(store, values);
        }
        return result;
    }

    private static void validatePreferences(JSONObject preferences, File work) throws Exception {
        for (Iterator<String> stores = preferences.keys(); stores.hasNext();) {
            String name = stores.next();
            if (!PREFS.contains(name)) throw new IOException("备份含有不支持的设置");
            JSONObject values = preferences.getJSONObject(name);
            for (Iterator<String> keys = values.keys(); keys.hasNext();) {
                String key = keys.next();
                JSONObject item = values.getJSONObject(key);
                validatePreference(item);
                if (name.equals(OFFLINE) && key.startsWith("r.")) {
                    String asset = new JSONObject(item.getString("value")).getString("path");
                    if (!asset.startsWith("audio/")) throw new IOException("音频索引异常");
                    assertEntry(asset);
                    if (!new File(work, asset).isFile()) throw new IOException("备份内缺少离线音频");
                }
            }
        }
    }

    private static void validatePreference(JSONObject item) throws Exception {
        switch (item.getString("type")) {
            case "String" -> item.getString("value");
            case "Boolean" -> item.getBoolean("value");
            case "Integer" -> item.getInt("value");
            case "Long" -> item.getLong("value");
            case "Float" -> item.getDouble("value");
            case "Set" -> item.getJSONArray("value");
            default -> throw new IOException("设置值类型异常");
        }
    }

    private static void applyPreferences(Context context, JSONObject prefs) throws Exception {
        for (Iterator<String> names = prefs.keys(); names.hasNext();) {
            String name = names.next();
            SharedPreferences.Editor editor = context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear();
            JSONObject group = prefs.getJSONObject(name);
            for (Iterator<String> keys = group.keys(); keys.hasNext();) {
                String key = keys.next();
                JSONObject item = group.getJSONObject(key);
                switch (item.getString("type")) {
                    case "String" -> editor.putString(key, item.getString("value"));
                    case "Boolean" -> editor.putBoolean(key, item.getBoolean("value"));
                    case "Integer" -> editor.putInt(key, item.getInt("value"));
                    case "Long" -> editor.putLong(key, item.getLong("value"));
                    case "Float" -> editor.putFloat(key, (float) item.getDouble("value"));
                    case "Set" -> {
                        JSONArray arr = item.getJSONArray("value");
                        Set<String> values = new HashSet<>();
                        for (int i = 0; i < arr.length(); i++) values.add(arr.getString(i));
                        editor.putStringSet(key, values);
                    }
                }
            }
            if (!editor.commit()) throw new IOException("无法恢复本地设置");
        }
    }

    private static void exportAudio(Context context, ZipOutputStream archive, JSONObject offline) throws Exception {
        File external = context.getExternalFilesDir(Environment.DIRECTORY_MUSIC);
        File local = new File(context.getFilesDir(), "local_music");
        File imported = new File(context.getFilesDir(), "portable-audio");
        List<String> missing = new ArrayList<>();
        for (Iterator<String> keys = offline.keys(); keys.hasNext();) {
            String key = keys.next();
            if (!key.matches("r\\.[a-f0-9]{64}")) continue;
            JSONObject item = offline.getJSONObject(key);
            JSONObject record = new JSONObject(item.getString("value"));
            File file = new File(record.getString("path")).getCanonicalFile();
            boolean owned = file.toPath().startsWith(local.getCanonicalFile().toPath())
                    || file.toPath().startsWith(imported.getCanonicalFile().toPath())
                    || (external != null && file.toPath().startsWith(new File(external, "offline").getCanonicalFile().toPath()));
            if (!owned || !file.isFile()) { missing.add(key); continue; }
            String ext = file.getName().replaceFirst("^.*\\.", "");
            if (!ext.matches("[a-zA-Z0-9]{1,8}")) ext = "audio";
            String label = "audio/" + key.substring(2) + "." + ext;
            addFile(archive, label, file);
            record.put("path", label);
            item.put("value", record.toString());
        }
        for (String key : missing) offline.remove(key);
    }

    private static void remapAudio(Context context, JSONObject group) throws Exception {
        if (group == null) return;
        for (Iterator<String> keys = group.keys(); keys.hasNext();) {
            String key = keys.next();
            if (!key.startsWith("r.")) continue;
            JSONObject item = group.getJSONObject(key);
            JSONObject record = new JSONObject(item.getString("value"));
            String label = record.getString("path");
            File target = new File(context.getFilesDir(), "portable-audio/" + label.substring("audio/".length()));
            record.put("path", target.getPath());
            item.put("value", record.toString());
        }
    }

    private static void validateDatabase(File file) throws Exception {
        Set<String> known = file.getName().equals(PROFILE_DB)
                ? new HashSet<>(Arrays.asList("interaction_event", "track_stats", "artist_stats",
                        "artist_daily_stats", "external_artist_map", "external_cache", "sqlite_sequence", "android_metadata"))
                : new HashSet<>(Arrays.asList("conversations", "turns", "sqlite_sequence", "android_metadata"));
        try (SQLiteDatabase db = SQLiteDatabase.openDatabase(file.getPath(), null, SQLiteDatabase.OPEN_READONLY);
             Cursor check = db.rawQuery("PRAGMA quick_check(1)", null);
             Cursor schema = db.rawQuery("SELECT type,name,sql FROM sqlite_master", null)) {
            int maxVersion = file.getName().equals(PROFILE_DB) ? 2 : 1;
            if (db.getVersion() < 1 || db.getVersion() > maxVersion
                    || !check.moveToFirst() || !"ok".equals(check.getString(0))) throw new IOException("数据库格式不兼容");
            while (schema.moveToNext()) {
                String kind = schema.getString(0);
                String sql = schema.getString(2);
                if ("index".equals(kind)) continue;
                if (!"table".equals(kind) || !known.remove(schema.getString(1)) || sql == null
                        || !sql.toUpperCase(Locale.ROOT).startsWith("CREATE TABLE "))
                    throw new IOException("数据库包含不支持的对象");
            }
            known.remove("sqlite_sequence");
            known.remove("android_metadata");
            if (db.getVersion() == 1 && file.getName().equals(PROFILE_DB)) known.remove("artist_daily_stats");
            if (!known.isEmpty()) throw new IOException("数据库缺少必要表");
        }
    }

    private static JSONObject readMetadata(File work) throws Exception {
        JSONObject metadata = new JSONObject(new String(Files.readAllBytes(new File(work, METADATA).toPath()), StandardCharsets.UTF_8));
        if (!"lunaxy-portable".equals(metadata.getString("format")) || metadata.getInt("version") != 1)
            throw new IOException("未知的 Lunaxy 备份版本");
        return metadata;
    }

    private static void assertEntry(String name) throws IOException {
        if (METADATA.equals(name) || name.equals("files/player-wallpaper.png")
                || name.equals("db/" + PROFILE_DB) || name.equals("db/" + CHAT_DB)
                || name.matches("audio/[a-f0-9]{64}\\.[a-zA-Z0-9]{1,8}")
                || name.matches("plans/plan-[a-zA-Z0-9._-]+\\.json")) return;
        throw new IOException("备份包含不受支持的文件");
    }

    private static void addFile(ZipOutputStream archive, String name, File file) throws IOException {
        archive.putNextEntry(new ZipEntry(name));
        try (InputStream in = new BufferedInputStream(new FileInputStream(file))) { copy(in, archive, LIMIT); }
        archive.closeEntry();
    }

    private static void installFile(File from, File to) throws IOException {
        ensureDirectory(to.getParentFile());
        AtomicFile target = new AtomicFile(to);
        FileOutputStream out = target.startWrite();
        try (InputStream in = new BufferedInputStream(new FileInputStream(from))) {
            copy(in, out, LIMIT);
            target.finishWrite(out);
        } catch (IOException error) {
            target.failWrite(out);
            throw error;
        }
    }

    private static long copy(InputStream in, OutputStream out, long limit) throws IOException {
        byte[] buffer = new byte[65536];
        long total = 0;
        for (int n; (n = in.read(buffer)) != -1;) {
            total += n;
            if (total > limit) throw new IOException("备份大小超出限制");
            out.write(buffer, 0, n);
        }
        return total;
    }

    private static void ensureDirectory(File dir) throws IOException {
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("无法创建备份目录");
    }

    private static void deleteTree(File file) {
        File[] children = file.listFiles();
        if (children != null) for (File child : children) deleteTree(child);
        file.delete();
    }
}
