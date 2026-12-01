package com.xingyu.music.data;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Music Intelligence 3.1: strictly observational, local-first listening analytics.
 * No playback state, networking, LLM inference, or database mutation in this module.
 * Only PLAY_START/PROGRESS/COMPLETE/SKIP/REPLAY are listening evidence.
 */
public final class ListeningAnalytics {
    public static final long DAY_MS = 86_400_000L;
    private ListeningAnalytics() { }

    public static final class Event {
        public final String type, trackKey, title, artist;
        public final long listenedDeltaMs, timestampMs;
        public Event(String type, String trackKey, String title, String artist, long listenedDeltaMs, long timestampMs) {
            this.type = safe(type); this.trackKey = safe(trackKey);
            this.title = safe(title); this.artist = safe(artist);
            this.listenedDeltaMs = Math.max(0L, listenedDeltaMs); this.timestampMs = timestampMs;
        }
    }

    public static final class Track {
        public final String title, artist;
        public final int starts, completes, skips, replays, previousStarts;
        public final long listenedMs, previousListenedMs, latestPlayedAt;
        public final double affinity;
        public final String trend;
        Track(String title, String artist, Counts current, Counts previous) {
            this.title = title; this.artist = artist;
            this.starts = current.starts; this.completes = current.completes;
            this.skips = current.skips; this.replays = current.replays;
            this.listenedMs = current.listenedMs; this.latestPlayedAt = current.latestPlayedAt;
            this.previousStarts = previous.starts; this.previousListenedMs = previous.listenedMs;
            this.affinity = score(current);
            this.trend = trend(current, previous);
        }
    }

    public static final class Report {
        public final int days, eventCount, startCount, uniqueTracks;
        public final long listenedMs;
        public final boolean truncated;
        public final String evidenceLevel;
        public final List<Track> topTracks;
        public final List<String> topArtists;
        Report(int days, int eventCount, int startCount, long listenedMs,
               int uniqueTracks, boolean truncated, String evidenceLevel,
               List<Track> topTracks, List<String> topArtists) {
            this.days=days; this.eventCount=eventCount; this.startCount=startCount;
            this.listenedMs=listenedMs; this.uniqueTracks=uniqueTracks;
            this.truncated=truncated; this.evidenceLevel=evidenceLevel;
            this.topTracks=Collections.unmodifiableList(topTracks);
            this.topArtists=Collections.unmodifiableList(topArtists);
        }
    }

    private static final class Counts {
        int starts, completes, skips, replays;
        long listenedMs, latestPlayedAt;
        void add(Event e) {
            if ("play_start".equals(e.type)) { starts++; latestPlayedAt=Math.max(latestPlayedAt,e.timestampMs); }
            else if ("progress".equals(e.type)) listenedMs += e.listenedDeltaMs;
            else if ("complete".equals(e.type)) completes++;
            else if ("skip".equals(e.type)) skips++;
            else if ("replay".equals(e.type)) replays++;
        }
    }
    private static final class Group {
        String title, artist;
        final Counts current=new Counts(), previous=new Counts();
        Group(Event e) { title=e.title; artist=e.artist; }
    }

    /** Input should be most-recent-first, but result correctness does not depend on event order. */
    public static Report analyze(List<Event> events, long nowMs, int days, int maxTracks, boolean truncated) {
        int windowDays = days == 30 ? 30 : 7;
        int take = Math.max(1, Math.min(20, maxTracks));
        long boundary = nowMs-windowDays*DAY_MS;
        long pastBoundary = nowMs-2L*windowDays*DAY_MS;
        Map<String,Group> groups=new LinkedHashMap<>();
        int observed=0, totalStarts=0;
        long totalListened=0L;
        for (Event e : events == null ? Collections.<Event>emptyList() : events) {
            if (e == null || e.timestampMs > nowMs || e.timestampMs < pastBoundary || e.title.isEmpty()) continue;
            if (!isListeningEvent(e.type)) continue;
            String key = identity(e);
            Group group = groups.get(key);
            if (group == null) { group = new Group(e); groups.put(key,group); }
            else if (e.timestampMs > group.current.latestPlayedAt) {
                // Source names might vary, but do not change a nonempty title into an empty one.
                if (!e.title.isEmpty()) group.title=e.title;
                if (!e.artist.isEmpty()) group.artist=e.artist;
            }
            if (e.timestampMs >= boundary) {
                group.current.add(e); observed++;
                if ("play_start".equals(e.type)) totalStarts++;
                if ("progress".equals(e.type)) totalListened+=e.listenedDeltaMs;
            } else group.previous.add(e);
        }
        List<Track> ranked=new ArrayList<>();
        Map<String,Double> artistScores=new LinkedHashMap<>();
        for (Group group: groups.values()) {
            Counts c=group.current;
            if (c.starts<=0 && c.listenedMs<=0 && c.completes<=0 && c.replays<=0) continue;
            Track track=new Track(group.title,group.artist,c,group.previous);
            if (track.affinity <= 0d || (c.listenedMs < 30_000L && c.completes==0 && c.replays==0 && c.starts<2)) continue;
            ranked.add(track);
            if (!group.artist.isEmpty()) {
                String artistKey=group.artist.toLowerCase(Locale.ROOT).trim();
                artistScores.put(artistKey,artistScores.getOrDefault(artistKey,0d)+Math.max(0d,track.affinity));
            }
        }
        ranked.sort(Comparator.comparingDouble((Track t)->t.affinity).reversed()
                .thenComparingLong(t->-t.listenedMs).thenComparing(t->t.title));
        List<String> artistNames=new ArrayList<>();
        List<Map.Entry<String,Double>> sortedArtist=new ArrayList<>(artistScores.entrySet());
        sortedArtist.sort((a,b)->Double.compare(b.getValue(),a.getValue()));
        for (Map.Entry<String,Double> a: sortedArtist) {
            if (a.getValue() <= 0d) continue;
            // Present one observed original spelling if present, not a fabricated artist.
            for (Track t: ranked) if (t.artist.equalsIgnoreCase(a.getKey())) { artistNames.add(t.artist); break; }
            if (artistNames.size()>=6) break;
        }
        String evidence = totalStarts >= 20 && ranked.size() >= 6 ? "high" :
                totalStarts >= 6 && ranked.size() >= 3 ? "medium" : "low";
        return new Report(windowDays,observed,totalStarts,totalListened,ranked.size(),truncated,
                evidence,new ArrayList<>(ranked.subList(0,Math.min(take,ranked.size()))),artistNames);
    }

    private static String trend(Counts current, Counts previous) {
        if (previous.starts<2 && previous.listenedMs<120_000L) return "new_in_window";
        double a=score(current), b=score(previous);
        if (a > b*1.45d && a-b>=1.5d) return "rising";
        if (b > a*1.45d && b-a>=1.5d) return "declining";
        return "steady";
    }
    private static double score(Counts c) {
        return 0.7d*c.starts + 1.8d*c.completes + 1.4d*c.replays
                + 1.6d*Math.log1p(c.listenedMs/60_000d) - 1.5d*c.skips;
    }
    private static boolean isListeningEvent(String t) {
        return "play_start".equals(t) || "progress".equals(t) || "complete".equals(t)
                || "skip".equals(t) || "replay".equals(t);
    }
    private static String identity(Event e) {
        String title = e.title.toLowerCase(Locale.ROOT).replaceAll("[\\s\\p{Punct}，。！？：；、“”‘’《》【】（）()·]+", "");
        String artist = e.artist.toLowerCase(Locale.ROOT).replaceAll("[\\s\\p{Punct}，。！？：；、“”‘’《》【】（）()·]+", "");
        return (title.isEmpty() || artist.isEmpty()) ? e.trackKey : title+"|"+artist;
    }
    private static String safe(String value) { return value==null ? "" : value.trim(); }
}
