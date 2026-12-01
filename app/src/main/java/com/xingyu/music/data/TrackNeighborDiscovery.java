package com.xingyu.music.data;

import android.content.Context;
import android.content.SharedPreferences;
import com.xingyu.music.model.Song;
import org.json.JSONArray;
import org.json.JSONObject;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * V97 optional recording-level neighbors. Metadata-only; never accesses streams or playback URLs.
 * MusicBrainz resolves one actual recording MBID, ListenBrainz Labs supplies collaborative neighbors.
 * Absent/unreliable evidence => NO fake BPM or fabricated similarity; caller uses old fallback.
 */
public final class TrackNeighborDiscovery {
    private static final long CACHE_TTL = 7L * 24 * 3600_000L;
    private static final String ALGORITHM =
        "session_based_days_7500_session_300_contribution_5_threshold_15_limit_50_skip_30_top_n_listeners_1000";
    private static final Object MUSICBRAINZ_LOCK = new Object();
    private static long lastMusicBrainz;
    private final SharedPreferences prefs;

    public TrackNeighborDiscovery(Context context) {
        prefs = context.getSharedPreferences("lunaxy_v97_track_similarity", Context.MODE_PRIVATE);
    }

    public static final class Neighbor {
        public final String title, artist;
        public final double confidence;
        public Neighbor(String title, String artist, double confidence) {
            this.title = title; this.artist = artist; this.confidence = Math.max(0d, Math.min(1d, confidence));
        }
    }

    public List<Neighbor> find(List<Song> favoriteSeeds, int limit) {
        if (favoriteSeeds == null || favoriteSeeds.isEmpty()) return Collections.emptyList();
        Map<String,Neighbor> out = new LinkedHashMap<>();
        int max = Math.max(1, Math.min(25, limit));
        for (int i = 0; i < Math.min(1, favoriteSeeds.size()) && out.size() < max; i++) {
            if (Thread.currentThread().isInterrupted()) break;
            Song seed = favoriteSeeds.get(i);
            if (seed == null) continue;
            List<Neighbor> neighbors = neighborsOf(seed);
            for (Neighbor item : neighbors) {
                if (item == null || (sameTitle(seed.title, item.title) &&
                        clean(seed.artist).equals(clean(item.artist)))) continue;
                out.putIfAbsent(clean(item.title) + "|" + clean(item.artist), item);
                if (out.size() >= max) break;
            }
        }
        return new ArrayList<>(out.values());
    }

    private List<Neighbor> neighborsOf(Song seed) {
        String id = Integer.toHexString((clean(seed.title) + "|" + clean(seed.artist)).hashCode());
        String key = "similar_" + id;
        long age = System.currentTimeMillis() - prefs.getLong(key + "_time", 0L);
        String cached = prefs.getString(key + "_data", "");
        if (!cached.isEmpty() && age >= 0L && age < ("[]".equals(cached) ? 20L * 60_000L : CACHE_TTL)) return parse(cached);
        try {
            String recordingMbid = resolveRecording(seed);
            if (recordingMbid.isEmpty()) return Collections.emptyList();
            Map<String,String> headers = new LinkedHashMap<>();
            headers.put("User-Agent", "LunaxyMusic/97 (Android; metadata discovery)");
            headers.put("Accept", "application/json");
            headers.put("Content-Type", "application/json; charset=UTF-8");
            String body = new JSONArray().put(new JSONObject()
                    .put("recording_mbids", new JSONArray().put(recordingMbid))
                    .put("algorithm", ALGORITHM)).toString();
            Http.Response response = Http.postRaw("https://labs.api.listenbrainz.org/similar-recordings/json",
                    headers, body, 4300);
            if (response.code != 200 || response.body == null) return Collections.emptyList();
            List<Neighbor> result = parse(response.body);
            prefs.edit().putString(key + "_data", result.isEmpty() ? "[]" : response.body)
                    .putLong(key + "_time", System.currentTimeMillis()).apply();
            return result;
        } catch (Exception ignored) { return Collections.emptyList(); }
    }

    private String resolveRecording(Song seed) {
        String id = Integer.toHexString((clean(seed.title) + "|" + clean(seed.artist)).hashCode());
        String cached = prefs.getString("mbid_" + id, "");
        if (!cached.isEmpty()) return cached;
        // MusicBrainz asks clients to stay at one request per second; shared process-wide gate.
        synchronized (MUSICBRAINZ_LOCK) {
            try {
                long wait = lastMusicBrainz + 1200L - System.currentTimeMillis();
                if (wait > 0) TimeUnit.MILLISECONDS.sleep(wait);
                lastMusicBrainz = System.currentTimeMillis();
                String query = "recording:\"" + seed.title.replace("\"", "") + "\" AND artist:\""
                        + seed.artist.replace("\"", "") + "\"";
                String url = "https://musicbrainz.org/ws/2/recording/?query="
                        + URLEncoder.encode(query, "UTF-8") + "&fmt=json&limit=3";
                Map<String,String> headers = new LinkedHashMap<>();
                headers.put("User-Agent", "LunaxyMusic/97 (Android; metadata discovery)");
                headers.put("Accept", "application/json");
                Http.Response res = Http.get(url, headers, 3000, 4000);
                if (res.code != 200) return "";
                JSONArray recordings = new JSONObject(res.body).optJSONArray("recordings");
                if (recordings == null) return "";
                for (int i = 0; i < recordings.length(); i++) {
                    JSONObject rec = recordings.optJSONObject(i);
                    if (rec == null || rec.optInt("score", 0) < 85
                            || !sameTitle(rec.optString("title", ""), seed.title)) continue;
                    // Search score alone cannot distinguish unrelated artists with same titles.
                    JSONArray credits = rec.optJSONArray("artist-credit");
                    if (credits != null && credits.length() > 0) {
                        JSONObject credit = credits.optJSONObject(0);
                        String foundArtist = credit == null ? "" : credit.optString("name", "");
                        if (!foundArtist.isEmpty() && !DiscoveryIdentity.normalize(foundArtist)
                                .equals(DiscoveryIdentity.normalize(seed.artist))) continue;
                    }
                    String mbid = rec.optString("id", "");
                    if (mbid.matches("[0-9a-fA-F-]{36}")) {
                        prefs.edit().putString("mbid_" + id, mbid).apply(); return mbid;
                    }
                }
            } catch (Exception ignored) { }
        }
        return "";
    }

    /** Flexible decoder: Labs deployments may wrap rows in a response object. */
    private static List<Neighbor> parse(String raw) {
        List<Neighbor> result = new ArrayList<>();
        try {
            Object parsed = new org.json.JSONTokener(raw).nextValue();
            extract(parsed, result, 0);
        } catch (Exception ignored) { }
        return result;
    }

    private static void extract(Object value, List<Neighbor> out, int depth) {
        if (value == null || depth > 5 || out.size() >= 50) return;
        if (value instanceof JSONArray) {
            JSONArray rows = (JSONArray) value;
            for (int i = 0; i < Math.min(rows.length(), 180) && out.size() < 50; i++)
                extract(rows.opt(i), out, depth + 1);
        } else if (value instanceof JSONObject) {
            JSONObject row = (JSONObject) value;
            String title = row.optString("recording_name", row.optString("title", ""));
            String artist = row.optString("artist_credit_name", row.optString("artist_name", ""));
            if (!title.trim().isEmpty() && !artist.trim().isEmpty()
                    && !row.optString("reference_mbid", "").equals(row.optString("recording_mbid", ""))) {
                double rawScore = row.optDouble("score", 0d);
                out.add(new Neighbor(title, artist, rawScore <= 1d ? rawScore : 1d - Math.exp(-rawScore / 80d)));
            }
            if (out.size() < 50) for (String key : new String[]{"results", "recordings", "similar_recordings", "data", "payload"})
                extract(row.opt(key), out, depth + 1);
        }
    }

    public static boolean sameTitle(String a, String b) { return !clean(a).isEmpty() && clean(a).equals(clean(b)); }
    private static String clean(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT).replaceAll("[\\p{P}\\p{Z}\\p{S}]+", "").trim();
    }
}
