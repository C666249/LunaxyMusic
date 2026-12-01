package com.xingyu.music.data;

import org.json.JSONArray;
import org.json.JSONObject;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Optional tag-based playlist candidate discovery. Never used to resolve an audio URL. */
public final class ListenBrainzTagDiscovery {
    private static final long CACHE_MS = 12L * 60 * 60 * 1000;
    private final PersonalizationStore store;
    public ListenBrainzTagDiscovery(PersonalizationStore store) { this.store = store; }
    public List<Track> cached(String tag, int limit) {
        String valid = MusicStyleEvidence.normalizeTag(tag);
        if (valid.isEmpty()) return Collections.emptyList();
        try {
            String raw = store.cachedExternalJson("intelligence3.tag-radio." + valid, CACHE_MS);
            return raw.isEmpty() ? Collections.emptyList() : decode(raw, limit);
        } catch (Exception ignored) { return Collections.emptyList(); }
    }
    public List<Track> discover(String tag, int limit) {
        String verifiedTag = MusicStyleEvidence.normalizeTag(tag);
        if (verifiedTag.isEmpty()) return Collections.emptyList();
        String key = "intelligence3.tag-radio." + verifiedTag;
        String raw = "";
        try { raw = store.cachedExternalJson(key, CACHE_MS); } catch (Exception ignored) { }
        if (raw.isEmpty()) {
            try {
                String prompt = "tag:(" + verifiedTag + ")";
                String url = "https://api.listenbrainz.org/1/explore/lb-radio?prompt="
                        + URLEncoder.encode(prompt, StandardCharsets.UTF_8.name()) + "&mode=medium";
                java.util.Map<String,String> headers = new java.util.LinkedHashMap<>();
                headers.put("User-Agent", "LunaxyMusic/3.0 (Android discovery)");
                headers.put("Accept", "application/json");
                Http.Response response = Http.get(url, headers, 2500, 3600);
                if (response.code == 200 && response.body != null && !response.body.isEmpty()) {
                    raw = response.body;
                    store.cacheExternalJson(key, raw);
                }
            } catch (Exception ignored) { }
        }
        return raw.isEmpty() ? Collections.emptyList() : decode(raw, limit);
    }
    private static List<Track> decode(String raw, int limit) {
        List<Track> out = new ArrayList<>();
        try {
            JSONObject root = new JSONObject(raw);
            JSONObject payload = root.optJSONObject("payload");
            JSONObject jspf = payload == null ? root.optJSONObject("jspf") : payload.optJSONObject("jspf");
            JSONObject playlist = jspf == null ? null : jspf.optJSONObject("playlist");
            JSONArray tracks = playlist == null ? null : playlist.optJSONArray("track");
            if (tracks == null) return out;
            for (int i = 0; i < tracks.length() && out.size() < Math.min(40, limit); i++) {
                JSONObject t = tracks.optJSONObject(i); if (t == null) continue;
                String title = t.optString("title", t.optString("track_name", "")).trim();
                String artist = t.optString("creator", t.optString("artist_name", "")).trim();
                if (!title.isEmpty() && !artist.isEmpty()) out.add(new Track(title, artist, "tag-radio"));
            }
        } catch (Exception ignored) { }
        return out;
    }
    public static final class Track {
        public final String title, artist, tag;
        Track(String title, String artist, String tag) { this.title=title; this.artist=artist; this.tag=tag; }
    }
}
