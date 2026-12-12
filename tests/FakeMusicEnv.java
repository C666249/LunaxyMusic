package com.xingyu.music.agent;

import com.xingyu.music.model.ImportedPlaylist;
import com.xingyu.music.model.Song;
import com.xingyu.music.data.RecommendationEngine;
import org.json.JSONObject;
import java.util.*;

/** Native ports only are fakes. Calls still pass the production registry, codecs and journal. */
public class FakeMusicEnv implements AgentEnvironment {
    public static Song song(String id) { return new Song("wy",id,id,"歌手","专辑","",180000L); }
    public final List<Song> queue = new ArrayList<>(List.of(song("A"),song("B"),song("C"),song("D"),song("E")));
    public Song playing = queue.get(0);
    public final List<Song> discoveries = new ArrayList<>(List.of(song("X"),song("Y"),song("Z"),song("W"),song("V")));
    public ImportedPlaylist saved = new ImportedPlaylist("p1", "收藏", "local", queue.subList(0,3), 12345L);
    public Runnable onEdit;
    public int writes, queueReads, playbackChanges, playlistWrites;
    public long timer;
    public boolean ignoreMove;
    public final List<Song> favorites=new ArrayList<>();
    public int favoriteWrites, searchCalls;
    public boolean discardFavorites;
    public long playPosition;
    public List<Song> agentFavorites(){return new ArrayList<>(favorites);}
    public void agentSaveFavorites(List<Song> ordered,List<Song> added){
        favoriteWrites++;
        if(discardFavorites)return;
        favorites.clear();favorites.addAll(ordered);
    }
    public List<Song> agentRecent(){return List.of(playing);}
    public List<ImportedPlaylist> agentPlaylists(){return List.of(saved);}
    public RecommendationEngine.PersonalizationInsights agentInsights(){return new RecommendationEngine.PersonalizationInsights();}
    public List<Song> agentRecommendations(String mode,int limit){return discoveries.subList(0,Math.min(limit,discoveries.size()));}
    public List<Song> agentSearchCatalog(String query,int limit){searchCalls++;return discoveries;}
    public List<ImportedPlaylist> agentCreatePlaylist(String name){throw new AssertionError("create");}
    public List<ImportedPlaylist> agentDeletePlaylist(String id){throw new AssertionError("delete");}
    public List<ImportedPlaylist> agentRenamePlaylist(String id,String name){
        if(!saved.id.equals(id))throw new AssertionError(id);
        playlistWrites++;
        saved=new ImportedPlaylist(id,name,saved.source,saved.songs,saved.importedAt);
        return agentPlaylists();
    }
    public List<ImportedPlaylist> agentSetPlaylistOrder(String id,List<Song> songs){
        if(!saved.id.equals(id))throw new AssertionError(id);
        playlistWrites++;
        saved=new ImportedPlaylist(id,saved.name,saved.source,songs,saved.importedAt);
        return agentPlaylists();
    }
    public List<ImportedPlaylist> agentAddSongsToPlaylist(String id,List<Song> songs){
        List<Song> full=new ArrayList<>();
        for(Song s:songs) if(saved.songs.stream().noneMatch(x->x.key().equals(s.key()))) full.add(s);
        full.addAll(saved.songs);
        return agentSetPlaylistOrder(id,full);
    }
    public List<ImportedPlaylist> agentRemoveSongsFromPlaylist(String id,List<String> keys){
        List<Song> full=new ArrayList<>(saved.songs);
        full.removeIf(s->keys.contains(s.key()));
        return agentSetPlaylistOrder(id,full);
    }
    public JSONObject agentPlaybackState(){
        return new JSONObject().put("connected",true).put("playing",true).put("preparing",false)
              .put("position_ms",playPosition+=100L).put("queue_index",queue.indexOf(playing)).put("queue_size",queue.size())
              .put("song",new JSONObject().put("title",playing.title).put("key",playing.key()));
    }
    public List<Song> agentQueueSnapshot(){queueReads++;return new ArrayList<>(queue);}
    public void agentPlaySong(Song song){playbackChanges++;playing=song;}
    public void agentPlayQueue(List<Song> items,int index){throw new AssertionError("playback reset");}
    public void agentQueueAdd(List<Song> songs,String position){
        writes++;queue.addAll("next".equals(position)?queue.indexOf(playing)+1:queue.size(),songs);
    }
    public void agentQueueInsertAt(List<Song> items,int slot){writes++;queue.addAll(slot,items);}
    public void agentQueueRemove(int i){
        if(queue.get(i)==playing)throw new AssertionError("removed active track");
        writes++;queue.remove(i);
    }
    public void agentQueueMove(int from,int to){writes++;if(!ignoreMove)queue.add(to,queue.remove(from));}
    public void agentQueuePlayAt(int i){playbackChanges++;playing=queue.get(i);}
    public void agentPlaybackAction(String action){playbackChanges++;}
    public void agentOpenExternalBrowser(String target){throw new AssertionError("browser");}
    public void agentSetSleepTimerMinutes(int minutes){timer=minutes*60000L;}
    public long agentSleepTimerRemainingMs(){return timer;}
    public void agentRunMusicEdit(Runnable edit){
        if(onEdit!=null){Runnable r=onEdit;onEdit=null;r.run();}
        edit.run();
    }
}
