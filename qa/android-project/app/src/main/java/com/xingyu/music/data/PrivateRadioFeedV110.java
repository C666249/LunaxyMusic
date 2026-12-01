package com.xingyu.music.data;

import com.xingyu.music.model.Song;
import com.xingyu.music.model.ImportedPlaylist;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * V111 private radio: discover unfamiliar tracks from user taste, rather than browsing a
 * single favorite artist's catalogue forever. No fabricated BPM or inferred acoustic tempo.
 * Genre searches are based only on playlist/album evidence; related artists come from an
 * anonymous collaborative metadata source. All candidates are resolved by normal providers.
 */
public final class PrivateRadioFeedV110 {
    public interface Catalog { List<Song> search(String query, int count, int page) throws Exception; }
    private PrivateRadioFeedV110() { }

    public static List<Song> nextBatch(Catalog catalog, List<Song> favorites,
            List<ImportedPlaylist> playlists, List<Song> history,
            Set<String> sessionSeen, int generation, int targetCount) {
        return nextBatch(catalog, favorites, playlists, history, sessionSeen,
                new ArrayList<>(), new ArrayList<>(), generation, targetCount);
    }

    public static List<Song> nextBatch(Catalog catalog, List<Song> favorites,
            List<ImportedPlaylist> playlists, List<Song> history,
            Set<String> sessionSeen, List<String> relatedArtists,
            List<String> recentlyPlayedArtists, int generation, int targetCount) {
        int max=Math.max(1,Math.min(16,targetCount));
        if (catalog==null) return new ArrayList<>();
        Set<String> known=new HashSet<>();
        if (favorites!=null) DiscoveryIdentity.add(known,favorites);
        if (history!=null) DiscoveryIdentity.add(known,history);
        if (playlists!=null) for (ImportedPlaylist p:playlists)
            if(p!=null&&p.songs!=null)DiscoveryIdentity.add(known,p.songs);
        if(sessionSeen!=null)known.addAll(sessionSeen);
        Set<String> recent=new HashSet<>();
        if(recentlyPlayedArtists!=null)for(String a:recentlyPlayedArtists)
            recent.add(DiscoveryIdentity.normalize(a));

        // Weighted taste seeds: favorites first, followed by user's own playlists and listening.
        LinkedHashMap<String,Song> artistSeeds=new LinkedHashMap<>();
        if (favorites!=null) for(Song s:favorites) seed(artistSeeds,s);
        if (playlists!=null) for(ImportedPlaylist p:playlists)
            if(p!=null&&p.songs!=null)for(Song s:p.songs)seed(artistSeeds,s);
        if (history!=null) for(Song s:history)seed(artistSeeds,s);
        ArrayList<String> searchQueries=new ArrayList<>();
        ArrayList<String> expectedArtists=new ArrayList<>();
        // Favor artists that collaborators actually connect to the listener's favorite artists.
        if(relatedArtists!=null&&!relatedArtists.isEmpty()) {
            int start=Math.floorMod(generation-1,relatedArtists.size());
            for(int i=0;i<relatedArtists.size()&&i<3;i++) {
                String a=relatedArtists.get((start+i)%relatedArtists.size());
                if(a!=null&&!a.trim().isEmpty()&&!artistSeeds.containsKey(DiscoveryIdentity.normalize(a)))
                    plan(searchQueries,expectedArtists,a.trim(),a.trim());
            }
        }
        // Style evidence comes from explicit playlist names / album metadata, not guesses by singer.
        List<String> styles=MusicStyleEvidence.discover(playlists,favorites,3);
        if(!styles.isEmpty()) {
            int start=Math.floorMod(generation-1,styles.size());
            for(int i=0;i<Math.min(2,styles.size());i++) {
                String style=styles.get((start+i)%styles.size());
                plan(searchQueries,expectedArtists,style,"");
            }
        }
        ArrayList<Song> seeds=new ArrayList<>(artistSeeds.values());
        // Familiar artist songs should be a small minority of a discovery feed.
        int familiarBudget=searchQueries.isEmpty()?3:1;
        if(!seeds.isEmpty()) {
            int start=Math.floorMod(generation-1,seeds.size());
            for(int i=0;i<Math.min(familiarBudget,seeds.size());i++) {
                Song seed=seeds.get((start+i)%seeds.size());
                plan(searchQueries,expectedArtists,seed.artist,seed.artist);
            }
        }
        if(searchQueries.isEmpty())return new ArrayList<>();
        int page=Math.max(1,1+Math.max(0,generation-1)/Math.max(1,searchQueries.size()));
        LinkedHashMap<String,Song> fresh=new LinkedHashMap<>();
        int calls=Math.min(5,searchQueries.size());
        for(int i=0;i<calls;i++){
            List<Song> hits;
            try {hits=catalog.search(searchQueries.get(i),24,page);}catch(Exception e){continue;}
            if(hits==null)continue;
            String expected=DiscoveryIdentity.normalize(expectedArtists.get(i));
            for(Song song:hits){
                if(!valid(song))continue;
                String key=DiscoveryIdentity.key(song);
                if(key.isEmpty()||known.contains(key))continue;
                // Related-artist queries must resolve to the actual searched artist.
                if(!expected.isEmpty() && !DiscoveryIdentity.normalize(song.artist).equals(expected))continue;
                fresh.putIfAbsent(key,song);
            }
        }
        // Alternate artists, delay recently shown artists, cap per artist to two per refill.
        List<Song> result=new ArrayList<>();
        Map<String,Integer> artistCounts=new LinkedHashMap<>();
        Set<String> chosen=new HashSet<>();
        for(int pass=0;pass<3&&result.size()<max;pass++){
            for(Map.Entry<String,Song> entry:fresh.entrySet()){
                if(result.size()>=max)break;
                Song s=entry.getValue();String artist=DiscoveryIdentity.normalize(s.artist);
                if(chosen.contains(entry.getKey()))continue;
                int n=artistCounts.getOrDefault(artist,0);
                if(n>=2)continue;
                if(pass==0&&(recent.contains(artist)||n!=0))continue;
                if(pass==1&&n!=0)continue;
                artistCounts.put(artist,n+1);
                chosen.add(entry.getKey());result.add(s);
            }
        }
        return result;
    }
    /** Rebalance legacy V110 snapshots; don't reopen on an all-one-singer batch. */
    public static List<Song> rebalanceCached(List<Song> cached,List<Song> favorites,List<Song> history){
        Set<String> known=new HashSet<>();
        if(favorites!=null)DiscoveryIdentity.add(known,favorites);
        if(history!=null)DiscoveryIdentity.add(known,history);
        Map<String,Integer> counts=new LinkedHashMap<>();
        List<Song> result=new ArrayList<>();
        if(cached==null)return result;
        for(Song s:cached){
            if(!valid(s)||known.contains(DiscoveryIdentity.key(s)))continue;
            String artist=DiscoveryIdentity.normalize(s.artist);
            if(counts.getOrDefault(artist,0)>=2)continue;
            counts.put(artist,counts.getOrDefault(artist,0)+1);
            result.add(s);
            if(result.size()>=12)break;
        }
        return result;
    }
    private static void plan(List<String> queries,List<String> expected,String query,String artist){
        if(query==null||query.trim().isEmpty())return;
        for(String x:queries)if(x.equalsIgnoreCase(query.trim()))return;
        queries.add(query.trim());expected.add(artist==null?"":artist.trim());
    }
    private static void seed(Map<String,Song> artists,Song s){
        if(valid(s))artists.putIfAbsent(DiscoveryIdentity.normalize(s.artist),s);
    }
    private static boolean valid(Song song){
        return song!=null && song.title!=null && song.artist!=null
                && !song.title.trim().isEmpty()&&!song.artist.trim().isEmpty()
                && song.sourceId!=null&&!song.sourceId.trim().isEmpty()
                && !DiscoveryIdentity.isBadDiscoveryVersion(song);
    }
}
