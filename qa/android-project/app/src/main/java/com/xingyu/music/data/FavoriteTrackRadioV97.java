package com.xingyu.music.data;

import android.content.Context;
import android.content.SharedPreferences;
import com.xingyu.music.model.Song;
import com.xingyu.music.model.ImportedPlaylist;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/** V97 favorite-TRACK-led discovery in a NEW module. R13/V96 RecommendationEngine stays byte frozen. */
public final class FavoriteTrackRadioV97 {
    public interface Catalog { List<Song> search(String query,int count) throws Exception; }
    private static final ExecutorService META_EXEC=Executors.newFixedThreadPool(2, r->{
        Thread t=new Thread(r,"Lunaxy-FavoriteTrackSimilar");t.setDaemon(true);return t;
    });
    private final RecommendationEngine fallback;
    private final PersonalizationStore behavior;
    private final TrackNeighborDiscovery similar;
    private final Catalog catalog;
    private final SharedPreferences prefs;
    private final SharedPreferences recommendationsPrefs;

    public FavoriteTrackRadioV97(Context context,RecommendationEngine fallback,
                                 PersonalizationStore behavior,Catalog catalog) {
        this.fallback=fallback;this.behavior=behavior;this.catalog=catalog;
        this.similar=new TrackNeighborDiscovery(context.getApplicationContext());
        this.prefs=context.getSharedPreferences("lunaxy_v97_radio",Context.MODE_PRIVATE);
        this.recommendationsPrefs=context.getSharedPreferences("xingyu_recommend_v2",Context.MODE_PRIVATE);
    }
    public List<Song> discover(List<Song> favorites,List<ImportedPlaylist> playlists,
                               List<Song> history,int limit,String style) {
        if (favorites==null || favorites.isEmpty()) return new ArrayList<>();
        int max=Math.max(1,Math.min(limit,30));
        // Entire radio discovery has a wall-clock budget; the Agnes caller must not wait on slow metadata.
        long deadline=System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(10800L);
        List<Song> seeds=seedTracks(favorites,6);
        Set<String> known=DiscoveryIdentity.known(favorites,playlists,history,behavior.knownTrackKeys());
        // Snapshot BEFORE invoking the legacy engine: it may record its own exposure on completion.
        Set<String> exposed=exposures();
        Future<List<TrackNeighborDiscovery.Neighbor>> neighborJob=META_EXEC.submit(()->similar.find(seeds,10));
        Future<List<Song>> fallbackJob=META_EXEC.submit(()->fallback.privateRadio(favorites,playlists,history,max,style));
        LinkedHashMap<String,Song> selected=new LinkedHashMap<>();
        List<TrackNeighborDiscovery.Neighbor> neighbors=Collections.emptyList();
        try { neighbors=neighborJob.get(4600L,TimeUnit.MILLISECONDS); }
        catch (Exception ignored) { neighborJob.cancel(true); }
        // Exact title/artist matching after returning from an independent collaborative index.

        for (int i=0;i<Math.min(6,neighbors.size()) && selected.size()<max;i++) {
            TrackNeighborDiscovery.Neighbor n=neighbors.get(i);
            long remaining=deadline-System.nanoTime();
            if(remaining<=TimeUnit.MILLISECONDS.toNanos(500L)) break;
            Future<List<Song>> catalogJob=META_EXEC.submit(()->catalog.search(n.title+" "+n.artist,8));
            try {
                List<Song> hits=catalogJob.get(Math.min(remaining,TimeUnit.MILLISECONDS.toNanos(3200L)),TimeUnit.NANOSECONDS);
                for(Song song:hits) {
                    if(song==null || !TrackNeighborDiscovery.sameTitle(song.title,n.title)
                            || !sameMainArtist(song.artist,n.artist)) continue;
                    add(selected,known,exposed,song,max); break;
                }
            }catch(Exception ignored) { catalogJob.cancel(true); }
        }
        // The pre-existing R13/V96 radar remains a safe fallback if the experimental index fails.
        try {
            long left=deadline-System.nanoTime();
            if(left<=0) { fallbackJob.cancel(true); return finish(selected); }
            List<Song> old=fallbackJob.get(Math.min(left,TimeUnit.MILLISECONDS.toNanos(1100L)),TimeUnit.NANOSECONDS);
            for(Song song:old) add(selected,known,exposed,song,max);
        }catch(Exception ignored) { fallbackJob.cancel(true); }
        return finish(selected);
    }
    private List<Song> finish(LinkedHashMap<String,Song> selected) {
        List<Song> result=new ArrayList<>(selected.values());
        if(!result.isEmpty()) markExposures(result);
        return result;
    }
    /** Verified collaborative neighbors for the Agent's explicitly named track, without artist-only guesswork. */
    public List<Song> confirmedSimilarTo(Song seed, List<Song> favorites,
                                         List<ImportedPlaylist> playlists, List<Song> history, int limit) {
        if (seed == null) return new ArrayList<>();
        int max=Math.max(1,Math.min(12,limit));
        Set<String> known=DiscoveryIdentity.known(favorites,playlists,history,behavior.knownTrackKeys());
        known.add(DiscoveryIdentity.key(seed));
        LinkedHashMap<String,Song> out=new LinkedHashMap<>();
        // A hard wall-clock budget protects Agnes tool turnaround on slow/free networks.
        long deadline=System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(6500L);
        Future<List<TrackNeighborDiscovery.Neighbor>> job = META_EXEC.submit(
                () -> similar.find(Collections.singletonList(seed), 10));
        List<TrackNeighborDiscovery.Neighbor> result=Collections.emptyList();
        try { result=job.get(3100L,TimeUnit.MILLISECONDS); }
        catch(Exception ignored) { job.cancel(true); }
        for(int i=0;i<Math.min(2,result.size()) && out.size()<max;i++) {
            TrackNeighborDiscovery.Neighbor n=result.get(i);
            long remaining=deadline-System.nanoTime();
            if(remaining<=TimeUnit.MILLISECONDS.toNanos(500L))break;
            Future<List<Song>> songsJob=META_EXEC.submit(()->catalog.search(n.title+" "+n.artist,8));
            try {
                List<Song> found=songsJob.get(Math.min(remaining,TimeUnit.MILLISECONDS.toNanos(3500L)),TimeUnit.NANOSECONDS);
                for(Song track:found) {
                    if(track!=null && TrackNeighborDiscovery.sameTitle(track.title,n.title)
                            && sameMainArtist(track.artist,n.artist)) {
                        add(out,known,Collections.emptySet(),track,max);break;
                    }
                }
            }catch(Exception ignored) { songsJob.cancel(true); }
        }
        return new ArrayList<>(out.values());
    }

    private static boolean sameMainArtist(String a,String b) {
        return DiscoveryIdentity.normalize(a).equals(DiscoveryIdentity.normalize(b))
                || DiscoveryIdentity.key("X",a).equals(DiscoveryIdentity.key("X",b));
    }
    private static void add(LinkedHashMap<String,Song> dest,Set<String> known,Set<String> exposed,Song song,int limit) {
        if(song==null || DiscoveryIdentity.isBadDiscoveryVersion(song)) return;
        String k=DiscoveryIdentity.key(song);
        if(k.isEmpty() || known.contains(k) || dest.size()>=limit) return;
        boolean alreadyExposed = exposed.contains(k);
        // Prefer novel discoveries, but do not starve the radio to only 2–3 songs when the
        // strict novelty filter leaves too few reliable results.
        if(alreadyExposed && dest.size() >= Math.min(limit, 6)) return;
        dest.putIfAbsent(k,song);
    }
    private List<Song> seedTracks(List<Song> favorites,int limit) {
        ArrayList<Song> out=new ArrayList<>(); LinkedHashSet<String> seen=new LinkedHashSet<>();
        long round=prefs.getLong("generation",0L)+1L;
        prefs.edit().putLong("generation",round).apply();
        int start=(int)Math.floorMod(round*3L,favorites.size());
        for(int i=0;i<favorites.size() && out.size()<limit;i++) {
            Song s=favorites.get((start+i)%favorites.size());
            if(s==null || DiscoveryIdentity.isBadDiscoveryVersion(s)) continue;
            if(seen.add(DiscoveryIdentity.key(s)))out.add(s);
        }
        return out;
    }
    private Set<String> exposures() {
        HashSet<String> out=new HashSet<>();
        try {
            JSONArray a=new JSONArray(recommendationsPrefs.getString("intelligence3_exposures","[]"));
            long since=System.currentTimeMillis()-14L*24*3600_000L;
            for(int i=0;i<a.length();i++) {
                JSONObject row=a.optJSONObject(i);
                if(row!=null && row.optLong("t",0L)>=since) out.add(row.optString("k",""));
            }
        }catch(Exception ignored) { }
        return out;
    }
    private synchronized void markExposures(List<Song> songs) {
        // Shares the original exposure cache so Daily/Radio/Agent avoid rediscovering each other's items.
        LinkedHashMap<String,Long> map=new LinkedHashMap<>();long now=System.currentTimeMillis();
        try {
            JSONArray old=new JSONArray(recommendationsPrefs.getString("intelligence3_exposures","[]"));
            for(int i=0;i<old.length();i++) {
                JSONObject o=old.optJSONObject(i);if(o==null) continue;
                String k=o.optString("k","");long t=o.optLong("t",0L);
                if(!k.isEmpty() && t>now-14L*24*3600_000L) map.put(k,t);
            }
        }catch(Exception ignored) { }
        for(Song s:songs) if(s!=null) map.put(DiscoveryIdentity.key(s),now);
        while(map.size()>240)map.remove(map.keySet().iterator().next());
        JSONArray next=new JSONArray();
        for(java.util.Map.Entry<String,Long> e:map.entrySet()){
            JSONObject o=new JSONObject();
            try{o.put("k",e.getKey()).put("t",e.getValue());}catch(Exception ignored){}
            next.put(o);
        }
        recommendationsPrefs.edit().putString("intelligence3_exposures",next.toString()).apply();
    }
}
