package com.xingyu.music.agent;
import android.content.Context;
import com.xingyu.music.model.Song;
import org.json.*;
import java.util.*;

final class QueuePosition154 {
    static int checks;
    static void check(boolean yes,Object msg){checks++;if(!yes)throw new AssertionError(msg);}
    static class Player extends FakeMusicEnv {
        int mode;
        public JSONObject agentPlaybackState(){return super.agentPlaybackState().put("play_mode",mode);}
        // Same coordinator used by the MainActivity forwarding method; verify the actual
        // single-add and move port sequence rather than a list.addAll shortcut.
        public void agentQueueInsertAt(List<Song> items,int slot){
            AgentQueueInsertion.insert(items,slot,new AgentQueueInsertion.Port<Song>(){
                public List<Song> snapshot(){return agentQueueSnapshot();}
                public int currentIndex(){return queue.indexOf(playing);}
                public String key(Song s){return s.key();}
                public void enqueueEnd(Song s){writes++;queue.removeIf(t->t.key().equals(s.key()));queue.add(s);}
                public void move(int f,int t){agentQueueMove(f,t);}
            });
        }
    }
    final Player p=new Player();
    final AgentToolRegistry reg=new AgentToolRegistry(new Context(),p);
    QueuePosition154(){p.queue.addAll(List.of(FakeMusicEnv.song("F"),FakeMusicEnv.song("G")));p.playing=p.queue.get(2);}
    JSONObject call(String tool,JSONObject args){return new JSONObject(reg.execute(tool,args));}
    JSONArray queue(){return call("get_play_queue",new JSONObject()).getJSONArray("queue");}
    JSONObject args(JSONArray refs){return new JSONObject().put("song_refs",refs);}
    JSONObject xy(){
        JSONArray hits=call("search_music_catalog",new JSONObject().put("query","X")).getJSONArray("tracks");
        return args(new JSONArray().put(ref(hits,0)).put(ref(hits,1)));
    }
    static String ref(JSONArray rows,int i){return rows.getJSONObject(i).getString("song_ref");}
    static void ok(JSONObject r){check(r.optBoolean("verified")&&r.optBoolean("success"),r);}
    static void no(JSONObject r){check(!r.optBoolean("success")&&r.optString("status").equals("not_executed"),r);}
    String order(){StringBuilder b=new StringBuilder();for(Song s:p.queue)b.append(s.title);return b.toString();}
    void hit(String goal,String after,int start,int upcoming){
        reg.beginMusicTurn(goal);queue();
        JSONObject request=xy().put("position","next"); // Provider consistently sends the V153 bad default.
        JSONObject r=call("add_to_queue",request);ok(r);
        check(order().equals(after),goal+" => "+order()+" not "+after);
        check(r.getInt("first_track_number")==start&&r.getInt("last_track_number")==start+1&&r.getInt("placed_count")==2,r);
        check(upcoming==0?!r.has("first_upcoming_number"):r.optInt("first_upcoming_number")==upcoming,r);
        check(p.playing.title.equals("C")&&p.playbackChanges==0,"replaced active track");
        ok(call("undo_last_music_action",new JSONObject()));check(order().equals("ABCDEFG"),order());
    }
    void placements(){
        hit("把这两首加入下一首","ABCXYDEFG",4,1);
        hit("排在接下来的第三首","ABCDEXYFG",6,3);
        hit("放到下第五首","ABCDEFGXY",8,5);
        hit("插到播放队列第三首","ABXYCDEFG",3,0);
        hit("放在队列第3首之后","ABCXYDEFG",4,1);
        hit("插在第3首前面","ABXYCDEFG",3,0);
        hit("把它们加到《F》后面","ABCDEFXYG",7,4);
        hit("加在 F 前面","ABCDEXYFG",6,3);
        hit("排在队尾","ABCDEFGXY",8,5);
        hit("把《第三首》加进队列，排在接下来的第五首","ABCDEFGXY",8,5);
        reg.beginMusicTurn("把队列第2首放到第5首");JSONArray rows=queue();
        JSONObject r=call("add_to_queue",args(new JSONArray().put(ref(rows,1))).put("position","next"));ok(r);
        check(order().equals("ACDEBFG")&&r.getInt("first_track_number")==5&&r.optInt("added_count")==0,r);
        ok(call("undo_last_music_action",new JSONObject()));
        reg.beginMusicTurn("放到待播的第三首");rows=queue();
        JSONArray x=xy().getJSONArray("song_refs");
        r=call("add_to_queue",args(new JSONArray().put(ref(rows,1)).put(x.get(0)).put(ref(rows,6))));
        ok(r);check(order().equals("ACDEBXGF"),order());check(r.getInt("first_upcoming_number")==3,r);
        ok(call("undo_last_music_action",new JSONObject()));check(order().equals("ABCDEFG"),order());
    }
    void conflicts()throws Exception{
        reg.beginMusicTurn("放到下第五首");queue();JSONObject a=xy();
        p.playing=p.queue.get(3);no(call("add_to_queue",a));check(p.writes==0,"stale playhead wrote");p.playing=p.queue.get(2);
        for(int mode:new int[]{1,2}){
            p.mode=mode;reg.beginMusicTurn("加入下一首");queue();
            no(call("add_to_queue",a));check(order().equals("ABCDEFG")&&p.mode==mode&&p.writes==0,"changed nonsequential queue");
        }
        reg.beginMusicTurn("添加到队列第4首");queue();ok(call("add_to_queue",a));check(order().equals("ABCXYDEFG")&&p.mode==2,"absolute list position prohibited/changed mode");
        ok(call("undo_last_music_action",new JSONObject()));p.mode=0;
        reg.beginMusicTurn("把X和Y加到接下来的第三首");queue();
        JSONObject dual=xy().put("position","next").put("upcoming_number",3);
        JSONObject expected=reg.expectedWrite("add_to_queue",dual);ok(call("add_to_queue",dual));check(reg.reconciled(expected),"correct relative result not recognized");
        p.playing=p.queue.get(1);check(!reg.reconciled(expected),"changed playhead reported same relative result");p.playing=p.queue.get(2);
        ok(call("undo_last_music_action",new JSONObject()));
        int before=p.writes;reg.beginMusicTurn("添加到下第三首");queue();reg.expectedWrite("add_to_queue",a);
        p.onEdit=()->p.mode=1;no(call("add_to_queue",a));check(p.writes==before,"mode changed while planning");p.mode=0;
        for(String bad:List.of("添加到第999首后面","插到《不在列表》之后","加在不存在的歌后面","加到无此歌手的《D》之后","排在接下来的第三首或待播第五首")){
            reg.beginMusicTurn(bad);queue();no(call("add_to_queue",a));check(p.writes==before,bad);
        }
        p.queue.clear();reg.beginMusicTurn("插到下一首");queue();no(call("add_to_queue",a));check(p.writes==before&&p.playbackChanges==0,"auto-started empty queue");
    }
    void anchors() throws Exception {
        p.queue.add(new Song("wy","second","D","歌手二","","",180000));
        String goal="把X和Y加入D后面";
        reg.beginMusicTurn(goal);queue();JSONObject a=xy().put("position","next");
        JSONObject prior=reg.expectedWrite("add_to_queue",a);check(prior.length()==0,prior);
        JSONObject r=call("add_to_queue",a);no(r);check(r.getString("choice_kind").equals("queue_anchor"),r);
        JSONArray choices=r.getJSONArray("options"),q=r.getJSONArray("choice_queue");check(choices.length()==2&&p.writes==0,r);
        JSONObject second=choices.getJSONObject(1);
        JSONObject expected=reg.expectedConfirmedQueueAnchor(a,second,goal,q);check(expected.has("id"),expected);
        ok(reg.confirmedQueueAnchor(a,second,goal,q));check(reg.reconciled(expected)&&order().equals("ABCDEFGDXY")&&p.playing.title.equals("C"),order());
        int writes=p.writes;no(reg.confirmedQueueAnchor(a,second,goal,q));check(p.writes==writes,"double tap repeated");
        ok(call("undo_last_music_action",new JSONObject()));
        reg.beginMusicTurn(goal);queue();r=call("add_to_queue",a);second=r.getJSONArray("options").getJSONObject(1);
        q=r.getJSONArray("choice_queue");reg.expectedConfirmedQueueAnchor(a,second,goal,q);writes=p.writes;
        final boolean[] active={true};p.onEdit=()->active[0]=false;
        no(reg.confirmedQueueAnchor(a,second,goal,q,()->active[0]));check(p.writes==writes,"new task interleaved before commit");
        reg.beginMusicTurn(goal);queue();r=call("add_to_queue",a);q=r.getJSONArray("choice_queue");
        second=r.getJSONArray("options").getJSONObject(1);Collections.swap(p.queue,0,1);
        no(reg.confirmedQueueAnchor(a,second,goal,q));check(p.writes==writes,"stale snapshot wrote");
        Collections.swap(p.queue,0,1);reg.beginMusicTurn(goal);queue();r=call("add_to_queue",a);q=r.getJSONArray("choice_queue");
        JSONObject forged=new JSONObject(r.getJSONArray("options").getJSONObject(1).toString()).put("track_number",3);
        no(reg.confirmedQueueAnchor(a,forged,goal,q));check(p.writes==writes,"unoffered choice");
        reg.beginMusicTurn(goal);queue();r=call("add_to_queue",a);q=r.getJSONArray("choice_queue");second=r.getJSONArray("options").getJSONObject(1);
        reg.beginMusicTurn("一个新问题");no(reg.confirmedQueueAnchor(a,second,goal,q));check(p.writes==writes,"old task revived");
    }
    /** Independent remove-all + single block insertion oracle: every playhead, every
     * three-song permutation of seven existing and two new tracks, every legal position. */
    static int exhaustivePlanOracle(){
        int n=0;
        List<Song> base=new ArrayList<>();for(String id:List.of("A","B","C","D","E","F","G"))base.add(FakeMusicEnv.song(id));
        List<Song> pool=new ArrayList<>(base);pool.add(FakeMusicEnv.song("X"));pool.add(FakeMusicEnv.song("Y"));
        for(int active=0;active<base.size();active++)for(Song a:pool)for(Song b:pool)for(Song c:pool){
            if(a==b||a==c||b==c||a==base.get(active)||b==base.get(active)||c==base.get(active))continue;
            List<Song> pick=List.of(a,b,c),keep=new ArrayList<>(base);keep.removeAll(pick);
            for(int at=0;at<=keep.size();at++){
                int old=at==keep.size()?base.size():base.indexOf(keep.get(at));
                List<Song> expected=new ArrayList<>(keep);expected.addAll(at,pick);
                AgentUndoJournal.Plan plan=new AgentUndoJournal.Plan("add_to_queue",base,active,null);
                plan.place(pick,old,0);
                if(!expected.equals(plan.after)||plan.after.get(plan.active)!=base.get(active))throw new AssertionError("absolute gap/order or active changed");
                n++;
                int upcoming=at-keep.indexOf(base.get(active));if(upcoming<1)continue;
                plan=new AgentUndoJournal.Plan("add_to_queue",base,active,null);plan.place(pick,0,upcoming);
                if(!expected.equals(plan.after)||plan.after.get(plan.active)!=base.get(active))throw new AssertionError("relative gap/order or active changed");
                n++;
            }
        }
        return n;
    }
    public static void main(String[] args)throws Exception{
        System.out.println("PASS independent oracle: "+exhaustivePlanOracle()+" attainable batch-placement plans");
        new QueuePosition154().placements();new QueuePosition154().conflicts();new QueuePosition154().anchors();
        System.out.println("PASS V154 queue positions, live cursor/mode, exact anchor choice, stale/forged option, batch and undo: "+checks+" behavioral assertions");
    }
}
