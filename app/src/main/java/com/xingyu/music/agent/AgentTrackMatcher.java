package com.xingyu.music.agent;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Conservative metadata match used ONLY for saving catalog identities into local playlists.
 * Never treats a karaoke, cover, live or remix as an exact request.
 */
public final class AgentTrackMatcher {
    private static final Pattern QUOTED = Pattern.compile("《([^》]{1,100})》");
    private AgentTrackMatcher() { }

    private static String clean(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT)
                .replaceAll("[\\s\\p{Punct}，。！？：；、《》【】（）·]+", "");
    }

    public static boolean matches(String query, String title, String artist) {
        String req = query == null ? "" : query.trim();
        String actualTitle = clean(title), actualArtist = clean(artist);
        if (req.isEmpty() || actualTitle.length() < 2 || actualArtist.isEmpty()) return false;
        String wantedTitle = "", wantedArtist = "";
        Matcher quoted = QUOTED.matcher(req);
        if (quoted.find()) {
            wantedTitle = clean(quoted.group(1));
            wantedArtist = clean((req.substring(0, quoted.start()) + " " + req.substring(quoted.end()))
                    .replace("的", ""));
        } else {
            String[] parts = req.split("\\s+[-—–－]\\s+", 2);
            if (parts.length == 2) {
                String one = clean(parts[0]), two = clean(parts[1]);
                if (one.equals(actualTitle)) { wantedTitle = one; wantedArtist = two; }
                else { wantedArtist = one; wantedTitle = two; }
            } else {
                // Unstructured queries are accepted only if they contain both exact title and
                // artist; ambiguous title-only queries must be resolved through song_ref first.
                String joined = clean(req);
                if (!joined.contains(actualTitle) || !joined.contains(actualArtist)) return false;
                wantedTitle = actualTitle;
                wantedArtist = actualArtist;
            }
        }
        if (wantedTitle.isEmpty() || wantedArtist.isEmpty() || !wantedTitle.equals(actualTitle)) return false;
        if (wantedArtist.equals(actualArtist)) return true;
        // Catalog sometimes credits collaborations with '/' or '、'; require a full participant.
        if (artist != null) {
            for (String credit : artist.split("[/、＆&,，;；]+")) {
                if (wantedArtist.equals(clean(credit))) return true;
            }
        }
        return false;
    }
}
