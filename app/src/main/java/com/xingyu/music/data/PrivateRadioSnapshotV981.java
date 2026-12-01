package com.xingyu.music.data;

import android.content.Context;
import android.content.SharedPreferences;
import com.xingyu.music.model.Song;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * Durable UI snapshot of the last successful private radio generation.
 * Separate from RecommendationEngine's exposure-based discovery cache.
 * Persists metadata and catalog identities only, never resolved streaming URLs.
 */
public final class PrivateRadioSnapshotV981 {
    private static final String PREFS = "lunaxy_private_radio_snapshot_v981";
    private static final String KEY = "songs";
    private static final String VERSION = "v1";
    private PrivateRadioSnapshotV981() { }

    public static List<Song> read(Context context, int limit) {
        ArrayList<Song> songs = new ArrayList<>();
        if (context == null) return songs;
        SharedPreferences prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (!VERSION.equals(prefs.getString("schema", ""))) return songs;
        try {
            JSONArray rows = new JSONArray(prefs.getString(KEY, "[]"));
            LinkedHashSet<String> seen = new LinkedHashSet<>();
            for (int i = 0; i < rows.length() && songs.size() < Math.max(1, limit); i++) {
                JSONObject obj = rows.optJSONObject(i);
                if (obj == null) continue;
                Song song = Song.fromJson(obj);
                if (song == null || song.sourceId.isEmpty() || song.title.trim().isEmpty()) continue;
                if (seen.add(song.key())) songs.add(song);
            }
        } catch (Exception ignored) { /* Corrupt cache must not prevent opening the page. */ }
        return songs;
    }

    /** Must run only after a successful explicit discovery, never when refresh fails. */
    public static void write(Context context, List<Song> songs) {
        if (context == null || songs == null || songs.isEmpty()) return;
        JSONArray rows = new JSONArray();
        LinkedHashSet<String> seen = new LinkedHashSet<>();
        for (Song song : songs) {
            if (song == null || song.sourceId.isEmpty() || !seen.add(song.key())) continue;
            rows.put(song.toJson());
            if (rows.length() >= 30) break;
        }
        if (rows.length() == 0) return;
        context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString("schema", VERSION).putString(KEY, rows.toString())
                .putLong("generated_at", System.currentTimeMillis()).apply();
    }
}
