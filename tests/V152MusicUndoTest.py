"""Invoke real V152 tool dispatch and journal, with simulated Android native ports."""
import tempfile
from pathlib import Path
from v152_registry_fixture import ROOT, fixture, put, run

with tempfile.TemporaryDirectory() as td:
    d=Path(td)
    sources,jar=fixture(d)
    put(d,'UndoCheck.java',r'''package com.xingyu.music.agent;

import android.content.Context;
import com.xingyu.music.model.Song;
import com.xingyu.music.model.ImportedPlaylist;
import java.util.*;
import org.json.*;
import static com.xingyu.music.agent.FakeMusicEnv.song;

public class UndoCheck {
    static int n;
    final Context context=new Context();
    final FakeMusicEnv env=new FakeMusicEnv();
    AgentToolRegistry tools=new AgentToolRegistry(context,env);
    JSONObject obj(Object... args){
        JSONObject out=new JSONObject();
        for(int i=0;i<args.length;i+=2)out.put((String)args[i],args[i+1]);
        return out;
    }
    static void ck(boolean value,Object detail){n++;if(!value)throw new AssertionError(detail);}
    JSONObject call(String name,Object... args){
        return new JSONObject(tools.execute(name,obj(args)));
    }
    JSONObject ok(String name,Object... args){
        JSONObject r=call(name,args);
        ck(r.optBoolean("success")&&r.optBoolean("verified"),name+": "+r);
        return r;
    }
    void denied(String name,Object... args){
        JSONObject r=call(name,args);
        ck(!r.optBoolean("success")&&"not_executed".equals(r.optString("status")),name+": "+r);
    }
    static String keys(List<Song> songs){
        StringBuilder out=new StringBuilder();
        for(Song song:songs)out.append(song.title);
        return out.toString();
    }
    void queue(String wanted){
        ck(wanted.equals(keys(env.queue)),wanted+" / "+keys(env.queue));
        ck(env.playbackChanges==0&&env.playing.title.equals("A"),"playback interrupted");
    }
    void playlist(String wanted){
        ck(wanted.equals(keys(env.saved.songs)),wanted+" / "+keys(env.saved.songs));
        ck(env.saved.id.equals("p1")&&env.saved.importedAt==12345L,"playlist identity changed");
    }
    void restart(){tools=new AgentToolRegistry(context,env);}
    void undo(){restart();ok("undo_last_music_action");}
    JSONArray read(){return call("get_play_queue").getJSONArray("queue");}
    String ref(JSONArray items,int i){return items.getJSONObject(i).getString("song_ref");}
    JSONArray xy(){
        JSONArray tracks=call("search_music_catalog","query","歌手").getJSONArray("tracks");
        return new JSONArray().put(ref(tracks,0)).put(ref(tracks,1));
    }
    void queueChecks() throws Exception {
        // Same registry.execute path as AgentRuntime; no result is inferred from generated prose.
        ok("add_to_queue","song_refs",xy());
        queue("AXYBCDE");
        ck(call("get_recent_actions").getBoolean("undo_available"),"no journal");
        undo();queue("ABCDE");
        denied("undo_last_music_action");
        ok("add_to_queue","song_refs",xy(),"upcoming_number",3);
        queue("ABCXYDE");undo();queue("ABCDE");
        String anchor=ref(read(),2);
        ok("add_to_queue","song_refs",xy(),"after_song_ref",anchor);
        queue("ABCXYDE");undo();queue("ABCDE");
        JSONArray base=read();
        ok("add_to_queue","song_refs",new JSONArray().put(ref(base,1)).put(ref(xyArray(),0)),"upcoming_number",3);
        queue("ACDBXE");undo();queue("ABCDE");
        read();ok("edit_play_queue","action","move","from",4,"to",1);queue("AEBCD");
        undo();queue("ABCDE");
        read();ok("edit_play_queue","action","remove","index",1);queue("ACDE");
        undo();queue("ABCDE");
        ck(env.queue.get(1).sourceId.equals("B"),"lost source metadata");
        read();denied("edit_play_queue","action","remove","index",0);
        queue("ABCDE");
        read();tools.beginMusicTurn();
        denied("edit_play_queue","action","move","from",1,"to",3);
        int before=env.writes;
        denied("add_to_queue","song_refs",xy(),"upcoming_number",30);
        denied("add_to_queue","song_refs",new JSONArray().put(xy().get(0)).put("stale"));
        ck(before==env.writes,"invalid input was dispatched");
        ok("build_smart_queue","limit",2,"apply",true,"upcoming_number",3);
        queue("ABCXYDE");undo();queue("ABCDE");
        JSONObject preview=call("build_smart_queue","limit",2,"apply",false);
        ck(!preview.getBoolean("applied"),"preview mutated");queue("ABCDE");
    }
    JSONArray xyArray(){return call("search_music_catalog","query","歌手").getJSONArray("tracks");}
    void playlistChecks() throws Exception {
        ok("add_songs_to_playlist","playlist","p1","song_refs",xy());playlist("XYABC");
        int writes=env.playlistWrites;
        JSONObject duplicate=ok("add_songs_to_playlist","playlist","p1","song_refs",xy());
        ck(!duplicate.getBoolean("changed")&&env.playlistWrites==writes,"duplicate wrote/overwrote undo");
        undo();playlist("ABC");
        ok("remove_songs_from_playlist","playlist","收藏","song_queries",new JSONArray().put("B"));
        playlist("AC");undo();playlist("ABC");
        JSONArray tracks=call("get_playlist","playlist","p1").getJSONObject("playlist").getJSONArray("tracks");
        ok("reorder_playlist","playlist","p1","ordered_song_refs",new JSONArray().put(ref(tracks,2)).put(ref(tracks,1)));
        playlist("CBA");undo();playlist("ABC");
        ok("rename_playlist","playlist","p1","new_name","测试");
        ck(env.saved.name.equals("测试"),"rename missing");undo();
        ck(env.saved.name.equals("收藏"),"name not restored");
        denied("add_songs_to_playlist","playlist","收","song_refs",xy());
        denied("remove_songs_from_playlist","playlist","收藏","song_refs",xy());
        denied("add_songs_to_playlist","playlist","收藏","song_refs",new JSONArray().put(xy().get(0)).put("bad"));
        playlist("ABC");queue("ABCDE");
        ok("rename_playlist","playlist","p1","new_name","用户歌单");
        env.saved.songs.add(song("手动添加"));
        denied("undo_last_music_action");playlist("ABC手动添加");
        ck(!call("get_recent_actions").getBoolean("undo_available"),"stale undo advertised");
        ck(env.saved.name.equals("用户歌单"),"manual edit overwritten");
        env.saved.songs.add(new Song("wy","other","B","另一歌手","","",180000L));
        denied("remove_songs_from_playlist","playlist","p1","song_queries",new JSONArray().put("B"));
    }
    void conflictChecks() throws Exception {
        read();Collections.swap(env.queue,1,2);
        denied("edit_play_queue","action","remove","index",1);
        ck(env.writes==0,"stale edit dispatched");
        Collections.swap(env.queue,1,2);
        read();
        env.onEdit=()->Collections.swap(env.queue,2,3);
        denied("edit_play_queue","action","move","from",1,"to",3);
        ck(env.writes==0,"time-of-check/time-of-use race");queue("ABDCE");
        JSONArray dup=read();env.queue.add(env.queue.get(1));dup=read();
        denied("add_to_queue","song_refs",xy(),"after_song_ref",ref(dup,1));
        env.queue.remove(env.queue.size()-1);
        ok("add_to_queue","song_refs",xy());
        int writes=env.writes;
        env.playing=env.queue.get(1);
        denied("undo_last_music_action");
        ck(env.writes==writes,"attempted to remove current");
        env.playing=env.queue.get(0);
        env.onEdit=()->env.queue.add(song("manual"));
        denied("undo_last_music_action");queue("AXYBDCEmanual");
        ck(env.writes==writes,"manual edit overwritten");
        read();env.ignoreMove=true;
        JSONObject result=call("edit_play_queue","action","move","from",2,"to",4);
        ck(!result.optBoolean("success")&&result.optString("status").equals("unconfirmed"),"no readback");
        queue("AXYBDCEmanual");
    }
    void anchorChecks() throws Exception {
        env.queue.add(new Song("wy","another","C","另一位","","",180000L));
        tools.beginMusicTurn("把这两首歌加到《C》之后");
        String anchor=ref(read(),2);
        denied("add_to_queue","song_refs",xy(),"after_song_ref",anchor);
        tools.beginMusicTurn("把这两首歌加到歌手的《C》之后");
        String wrong=ref(read(),3);
        denied("add_to_queue","song_refs",xy(),"after_song_ref",wrong);
        ck(env.writes==0,"ambiguous or wrong anchor was used");
        ok("add_to_queue","song_refs",xy(),"after_song_ref",anchor);
        queue("ABCXYDEC");
        undo();queue("ABCDEC");
    }
    void recoveryChecks() throws Exception {
        JSONObject args=obj("song_refs",xy(),"upcoming_number",3);
        JSONObject planned=tools.expectedWrite("add_to_queue",args);
        ck(!tools.reconciled(planned),"intent is not execution");
        JSONObject result=new JSONObject(tools.execute("add_to_queue",args));
        ck(result.optBoolean("verified"),result);
        int writes=env.writes;
        restart();
        ck(tools.reconciled(new JSONObject(planned.toString())),"queue reconciliation");
        ck(env.writes==writes,"replayed completed action");
        queue("ABCXYDE");
        undo();queue("ABCDE");
        args=obj("playlist","p1","new_name","新歌单");
        planned=tools.expectedWrite("rename_playlist",args);
        env.saved.songs.add(song("manual"));
        result=new JSONObject(tools.execute("rename_playlist",args));
        ck("not_executed".equals(result.optString("status"))&&env.playlistWrites==0,"preflight drift");
        ck(!tools.reconciled(planned),"wrong target matched");
        args=obj("playlist","p1","new_name","新歌单");
        planned=tools.expectedWrite("rename_playlist",args);
        result=new JSONObject(tools.execute("rename_playlist",args));
        ck(result.optBoolean("verified")&&tools.reconciled(planned),"playlist reconciliation");
        undo();playlist("ABCmanual");
        env.onEdit=()->env.playing=env.queue.get(1);
        denied("add_to_queue","song_refs",xy(),"upcoming_number",3);
        ck(env.writes==writes+2,"playhead raced with insertion");
    }
    public static void main(String[] args)throws Exception {
        new UndoCheck().queueChecks();
        new UndoCheck().playlistChecks();
        new UndoCheck().conflictChecks();
        new UndoCheck().anchorChecks();
        new UndoCheck().recoveryChecks();
        System.out.println("PASS V152: "+n+" registry/queue/playlist/undo/receipt assertions");
    }
}
''')
    run(d,sources+[ROOT/'tests/FakeMusicEnv.java'],jar,'com.xingyu.music.agent.UndoCheck')
