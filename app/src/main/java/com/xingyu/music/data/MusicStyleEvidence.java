package com.xingyu.music.data;

import com.xingyu.music.model.ImportedPlaylist;
import com.xingyu.music.model.Song;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Genre clues are grounded in user playlist names or explicit metadata, never inferred BPM/groove. */
public final class MusicStyleEvidence {
    private MusicStyleEvidence() { }
    private static final String[][] TAGS = {
        {"r&b", "r&b", "rnb", "rhythm and blues", "节奏布鲁斯"},
        {"neo soul", "neo soul", "neo-soul", "neosoul"},
        {"soul", "soul", "灵魂乐"},
        {"jazz", "jazz", "爵士"},
        {"hip hop", "hip hop", "hip-hop", "嘻哈"},
        {"funk", "funk", "放克"},
        {"city pop", "city pop", "citypop"},
        {"lo-fi", "lo-fi", "lofi", "低保真"},
        {"electronic", "electronic", "电子乐"},
        {"indie", "indie", "独立音乐"},
        {"rock", "rock", "摇滚"},
        {"folk", "folk", "民谣"},
        {"pop", "pop", "流行音乐"},
        {"disco", "disco"},
        {"downtempo", "downtempo", "慢拍"}
    };
    /** A direct recommendation must bind a whole alias, not “pop” inside
     * an unsupported compound genre or “rock” inside an artist name. */
    public static String exactTag(String value) {
        if (value == null) return "";
        String key = java.text.Normalizer.normalize(value, java.text.Normalizer.Form.NFKC)
                .toLowerCase(Locale.ROOT).replaceAll("\\s+", "");
        if ("节奏蓝调".equals(key)) key = "r&b";
        for (String[] group : TAGS) for (String alias : group) {
            if (key.equals(alias.replace(" ", ""))) return "r&b".equals(group[0]) ? "R&B" : group[0];
        }
        return "";
    }
    /** A semantic plan may only reuse a genre explicitly present outside a
     * quoted playlist name. Consume compound aliases first (neo soul / city pop)
     * and reject disagreement. Do not match "rock" in "rockstar". */
    public static String mentionedStyle(String masked){
        String remaining=java.text.Normalizer.normalize(masked,java.text.Normalizer.Form.NFKC)
                .toLowerCase(Locale.ROOT).replaceAll("\\s+","").replace("节奏蓝调","r&b");
        String found="";
        for(String[] group:TAGS)for(int i=1;i<group.length;i++){
            String key=group[i].replace(" ","");
            if(!remaining.contains(key))continue;
            String without=remaining.replaceAll("(?<![a-z])"+java.util.regex.Pattern.quote(key)+"(?![a-z])"," ");
            if(without.equals(remaining))continue;
            String tag=exactTag(group[0]);
            if(!found.isEmpty()&&!tag.equals(found))return "";
            found=tag;
            remaining=without;
        }
        return found;
    }
    public static String catalogCategory(String style) {
        return switch (exactTag(style)) {
            case "R&B","soul" -> "R&B/Soul";
            case "jazz" -> "爵士";
            case "rock" -> "摇滚";
            case "folk" -> "民谣";
            case "hip hop" -> "说唱";
            case "electronic" -> "电子";
            case "pop" -> "流行";
            case "indie" -> "独立";
            default -> "";
        };
    }
    public static String normalizeTag(String value) {
        if (value == null) return "";
        String lower = value.toLowerCase(Locale.ROOT).replace('＆','&');
        for (String[] group : TAGS) for (int i = 1; i < group.length; i++)
            if (lower.equals(group[i]) || lower.contains(group[i])) return group[0];
        return "";
    }
    public static List<String> discover(List<ImportedPlaylist> playlists, List<Song> favorites, int limit) {
        Map<String,Integer> weights = new LinkedHashMap<>();
        if (playlists != null) for (ImportedPlaylist p : playlists) {
            if (p == null || p.songs == null || p.songs.isEmpty()) continue;
            String genre = normalizeTag(p.name);
            if (!genre.isEmpty()) weights.put(genre, weights.getOrDefault(genre, 0) + Math.min(20, p.songs.size()));
        }
        if (favorites != null) for (Song s : favorites) {
            if (s == null) continue;
            String genre = normalizeTag(s.album);
            if (!genre.isEmpty()) weights.put(genre, weights.getOrDefault(genre, 0) + 1);
        }
        List<Map.Entry<String,Integer>> ranked = new ArrayList<>(weights.entrySet());
        ranked.sort((a,b) -> Integer.compare(b.getValue(), a.getValue()));
        List<String> results = new ArrayList<>();
        for (Map.Entry<String,Integer> e : ranked) { results.add(e.getKey()); if (results.size() >= limit) break; }
        return results;
    }
}
