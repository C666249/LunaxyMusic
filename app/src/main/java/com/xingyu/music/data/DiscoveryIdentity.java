package com.xingyu.music.data;

import com.xingyu.music.model.Song;
import com.xingyu.music.model.ImportedPlaylist;
import java.text.Normalizer;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** V3 discovery identity: a track is not new merely because another provider has a new id/duration. */
public final class DiscoveryIdentity {
    private DiscoveryIdentity() { }
    public static String normalize(String raw) {
        String value = Normalizer.normalize(raw == null ? "" : raw.toLowerCase(Locale.ROOT), Normalizer.Form.NFKC);
        return value.replaceAll("[\\s\\p{Punct}，。！？：；、“”‘’《》【】（）()·•]+", "");
    }
    /** Includes primary artist: covers by OTHER artists remain distinct songs, not false duplicates. */
    public static String key(Song s) { return s == null ? "" : key(s.title, s.artist); }
    public static String key(String title, String artist) {
        String cleaned = title == null ? "" : title.trim();
        // These editions of the SAME title/artist should never be called an unheard new song.
        cleaned = cleaned.replaceAll("(?i)\\s*[（(\\[【]\\s*(?:live|现场|現場|remaster(?:ed)?|重制|重製|伴奏|纯音乐|純音樂|cover|翻唱|remix|dj|钢琴版|鋼琴版|acoustic)[^）)\\]】]*[）)\\]】]\\s*$", "");
        String a = artist == null ? "" : artist;
        String[] split = a.split("(?i)\\s*(?:,|，|/|;|；|&| feat\\.? | ft\\.? |、)\\s*");
        return normalize(cleaned) + "|" + normalize(split.length > 0 ? split[0] : a);
    }
    public static String fromLegacyKey(String legacy) {
        if (legacy == null) return "";
        int last = legacy.lastIndexOf('|');
        if (last < 0) return "";
        String base = legacy.substring(0, last);
        int artist = base.indexOf('|');
        if (artist < 0) return "";
        return key(base.substring(0, artist), base.substring(artist + 1));
    }
    public static Set<String> known(List<Song> favorites, List<ImportedPlaylist> playlists,
                                    List<Song> history, List<String> persistedKeys) {
        Set<String> result = new HashSet<>();
        add(result, favorites); add(result, history);
        if (playlists != null) for (ImportedPlaylist playlist : playlists)
            if (playlist != null) add(result, playlist.songs);
        if (persistedKeys != null) for (String legacy : persistedKeys) {
            String key = fromLegacyKey(legacy);
            if (!key.isEmpty()) result.add(key);
        }
        return result;
    }
    public static void add(Set<String> result, List<Song> source) {
        if (result == null || source == null) return;
        for (Song s : source) if (s != null) result.add(key(s));
    }
    public static boolean isBadDiscoveryVersion(Song song) {
        if (song == null) return true;
        // Prefer complete, recognizable releases, not covers, snippets and karaoke.
        String title = normalize(song.title);
        String album = normalize(song.album);
        if (title.endsWith("live") || title.endsWith("现场") || title.endsWith("現場")) return true;
        for (String marker : new String[]{"翻唱","伴奏","纯音乐","钢琴版","片段","铃声","dj版",
                "cover","karaoke","typebeat","instrumental","spedup","slowed","remix","现场版","live版"}) {
            String m = normalize(marker);
            if (title.contains(m) || album.contains(m)) return true;
        }
        return song.durationMs > 0 && song.durationMs < 65_000;
    }
}
