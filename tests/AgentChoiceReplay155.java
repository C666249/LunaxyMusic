package com.xingyu.music.agent;

import android.content.Context;
import com.xingyu.music.model.ImportedPlaylist;
import com.xingyu.music.model.Song;
import org.json.*;
import java.util.*;
import java.util.concurrent.TimeUnit;

/** Real user text, AgentRuntime, policy, persistent receipts and native registry. Only Android
 * storage/player and model transport ports are fakes. Do not assert against source strings. */
final class AgentChoiceReplay155 implements AgentRuntime.Listener {
    static final class Device extends FakeMusicEnv {
        final List<ImportedPlaylist> lists=new ArrayList<>();
        int timerWrites,mode;
        public JSONObject agentPlaybackState(){return super.agentPlaybackState().put("play_mode",mode);}
        Device(){
            lists.add(new ImportedPlaylist("local-a","晚风","local",List.of(song("A")),10));
            lists.add(new ImportedPlaylist("local-b","晚风","local",List.of(song("B"),song("C")),20));
            lists.add(new ImportedPlaylist("local-c","随笔","local",List.of(song("D")),30));
        }
        public List<ImportedPlaylist> agentPlaylists(){return new ArrayList<>(lists);}
        int index(String id){for(int i=0;i<lists.size();i++)if(lists.get(i).id.equals(id))return i;throw new AssertionError(id);}
        public List<ImportedPlaylist> agentAddSongsToPlaylist(String id,List<Song> songs){
            int i=index(id);ImportedPlaylist p=lists.get(i);List<Song> all=new ArrayList<>();
            for(Song s:songs)if(p.songs.stream().noneMatch(x->x.key().equals(s.key())))all.add(s);
            all.addAll(p.songs);lists.set(i,new ImportedPlaylist(id,p.name,p.source,all,p.importedAt));
            playlistWrites++;return agentPlaylists();
        }
        public List<ImportedPlaylist> agentRenamePlaylist(String id,String name){
            int i=index(id);ImportedPlaylist p=lists.get(i);
            lists.set(i,new ImportedPlaylist(id,name,p.source,p.songs,p.importedAt));
            playlistWrites++;return agentPlaylists();
        }
        public void agentSetSleepTimerMinutes(int minutes){timerWrites++;super.agentSetSleepTimerMinutes(minutes);}
    }
    final Context ctx=new Context();final Device env=new Device();
    final AgentRuntime rt=new AgentRuntime(ctx,new AgentConfigStore(),new AgentToolRegistry(ctx,env));
    AgentRuntime.ChoiceForm form;
    String status,answer;final List<String> events=new ArrayList<>();
    public void onChoice(AgentRuntime.ChoiceForm f){form=f;}
    public void onStatus(String s){}
    public void onToolStart(String t,String a){events.add(t);}
    public void onToolResult(String t,boolean ok,String p){}
    public void onTaskOutcome(String s){status=s;}
    public void onAssistant(String s){answer=s;}
    public void onError(String s){answer=s;}
    void check(boolean v,String msg){if(!v)throw new AssertionError(msg+" | "+status+" "+answer+" "+events);}
    void turn(String goal,JSONObject...replies)throws Exception{
        status=null;answer=null;form=null;events.clear();AgentModelClient.requests.clear();
        AgentModelClient.scripted.clear();AgentModelClient.scripted.addAll(Arrays.asList(replies));
        rt.sendCancellable(goal,this).get(10,TimeUnit.SECONDS);
    }
    void pick(AgentRuntime.ChoiceForm f,int...rows)throws Exception{
        status=null;answer=null;form=null;rt.choose(f,rows,this).get(10,TimeUnit.SECONDS);
    }
    JSONObject saved(){return new AgentLocalState(ctx).object("task");}
    void waiting(String text){check("waiting_confirmation".equals(status)&&form!=null&&form.title.contains(text),"wanted panel "+text);}
    static JSONObject fn(String name,JSONObject args){
        return new JSONObject().put("id",UUID.randomUUID().toString()).put("type","function")
                .put("function",new JSONObject().put("name",name).put("arguments",args.toString()));
    }
    static JSONObject calls(JSONObject...calls){return new JSONObject().put("tool_calls",new JSONArray(Arrays.asList(calls)));}
    static JSONObject plan(){return new JSONObject().put("content","{}");}
    static JSONObject args(String key,String value){return new JSONObject().put(key,value);}
    void destination()throws Exception{
        String goal="把队列第3首加入播放队列，再设置30分钟后暂停";
        turn(goal);waiting("位置");String id=saved().getString("id");AgentRuntime.ChoiceForm old=form;
        check(!form.multiple&&form.labels.size()==2&&form.labels.get(0).contains("下一首")&&form.labels.get(1).contains("队尾"),"positions");
        check(env.timerWrites+env.writes==0,"early mutation");
        env.playing=env.queue.get(1);pick(old,0);waiting("变化");check(env.timerWrites+env.writes==0,"stale playhead");
        check(!rt.ownsChoice(old)&&rt.ownsChoice(form),"stale form revived");
        AgentRuntime.ChoiceForm fresh=form;pick(old,1);check("rejected".equals(status)&&rt.ownsChoice(fresh),"replayed old panel stole fresh panel");
        pick(fresh,1);
        check("completed".equals(status)&&env.queue.get(4).title.equals("C")&&env.writes==1&&env.timer==1800000L&&env.timerWrites==1,"tail + timer");
        check(saved().getString("id").equals(id)&&!saved().has("choice_pending"),"lost task");
        pick(fresh,0);check("rejected".equals(status)&&env.writes==1&&env.timerWrites==1,"double write");
        turn("把队列第5首加入播放队列");waiting("位置");env.onEdit=rt::invalidateChoices;pick(form,0);
        check(!"completed".equals(status)&&env.writes==1,"closed in dispatch");
        turn("把队列第5首加入播放队列");waiting("位置");pick(form,0);
        check("completed".equals(status)&&env.writes==2&&env.queue.get(2).title.equals("C"),"next");
        check(AgentModelClient.requests.isEmpty(),"used provider for local placement");
        System.out.println("PASS 155 destination: live next/end, stale playhead refresh, double tap, in-commit cancellation, verified timer once");
    }
    void playlists()throws Exception{
        String goal="从播放队列选几首加入歌单《晚风》，再设置20分钟后暂停";
        turn(goal);waiting("歌曲");check(form.multiple,"multi");AgentRuntime.ChoiceForm old=form;
        Collections.swap(env.queue,0,1);pick(old,2,3);waiting("变化");check(env.playlistWrites==0,"stale source");
        pick(form,4,3);waiting("歌单");check(!form.multiple&&form.labels.size()==2&&!form.labels.get(0).equals(form.labels.get(1)),"playlist labels");
        Collections.swap(env.lists,0,1);pick(form,1);waiting("变化");check(env.playlistWrites==0,"reordered list committed");
        pick(form,0);check("completed".equals(status)&&env.playlistWrites==1&&env.timerWrites==1,"playlist + timer");
        check(env.lists.get(0).id.equals("local-b")&&env.lists.get(0).songs.stream().map(s->s.title).toList().equals(List.of("E","D","B","C")),"wrong playlist/order");
        check(env.writes+env.playbackChanges==0&&AgentModelClient.requests.isEmpty(),"unrelated tool");
        turn("把队列第3首加入歌单《晚风》");waiting("歌单");pick(form,(int[])null);
        check("cancelled".equals(status)&&env.playlistWrites==1,"cancel");
        turn("把队列第3首加入歌单《随笔》");check("completed".equals(status)&&env.playlistWrites==2,"unique playlist should not require extra choice");
        System.out.println("PASS 155 queue songs → playlist → timer: bound ordered IDs, stale source/destination refresh, duplicate targets, cancel, unique direct");
    }
    void provider()throws Exception{
        JSONObject read=fn("get_play_queue",new JSONObject());
        JSONObject add=fn("add_to_queue",new JSONObject().put("song_refs",new JSONArray().put("song_3")).put("position","next"));
        JSONObject rename=fn("rename_playlist",args("playlist","local-a").put("new_name","清晨"));
        JSONObject timer=fn("set_sleep_timer",new JSONObject().put("minutes",15));
        String request="把歌单《晚风》改名为《清晨》，再设置15分钟后暂停";
        turn(request,plan(),calls(rename,rename,timer));
        check(form==null&&env.playlistWrites==0&&env.timerWrites==0&&!"completed".equals(status),"duplicate id envelope accepted");
        JSONObject duplicate=new JSONObject(rename.toString()).put("id",UUID.randomUUID().toString());
        turn(request,plan(),calls(rename,duplicate,timer));
        waiting("歌单");check(env.playlistWrites==0&&env.timerWrites==0,"guessed id bypassed");
        pick(form,1);check("completed".equals(status)&&env.lists.get(1).name.equals("清晨")&&env.lists.get(0).name.equals("晚风"),"wrong identity");
        check(env.playlistWrites==1&&env.timerWrites==1,"lost same-batch continuation or duplicated");
        env.queue.add(new Song("wy","echo1","回声","甲","","",10000));
        env.queue.add(new Song("wy","echo2","回声","乙","","",10000));
        JSONObject addList=fn("add_songs_to_playlist",args("playlist","随笔").put("song_refs",new JSONArray().put("song_3")));
        turn("把队列第3首加入《回声》后面，同时添加到歌单《随笔》，再设置15分钟后暂停",plan(),calls(read),calls(add),calls(addList,timer));
        waiting("插入");Collections.swap(env.queue,5,6);pick(form,1);waiting("变化");check(env.writes==0&&env.playlistWrites==1,"stale anchor");
        pick(form,0);check("completed".equals(status)&&env.playlistWrites==2&&env.timerWrites==2&&env.writes==1,"multi-goal recovery");
        check(env.queue.get(5).title.equals("C")&&env.lists.get(2).songs.get(0).title.equals("C"),"incorrect anchor or playlist");
        JSONObject next=AgentModelClient.requests.get(3);
        check(!next.getJSONArray("tools").toString().contains("add_to_queue")&&next.toString().contains("first_track_number"),"lost receipt, completed write re-exposed");
        System.out.println("PASS 155 model continuation: duplicate-playlist guessed ID blocked, same-batch dedup, stale anchor refresh, next-round verified receipt + remaining tools");
    }
    void isolation()throws Exception{
        String request="把歌单《晚风》改名为《清晨》，再设置15分钟后暂停";
        JSONObject rename=fn("rename_playlist",args("playlist","local-a").put("new_name","清晨"));
        turn(request,plan(),calls(rename));
        waiting("歌单");String before=saved().getString("id");int n=AgentModelClient.requests.size();
        AgentConfigStore.testKey="switched-test-account";
        try{pick(form,1);}finally{AgentConfigStore.testKey="mock";}
        check("rejected".equals(status)&&!saved().toString().contains("switched-test-account")&&
                before.equals(saved().getString("id"))&&env.playlistWrites==0&&env.timerWrites==0&&
                n==AgentModelClient.requests.size(),"same endpoint changed account leaked a continuation");
        turn("推荐几首让我选一首播放",calls(fn("get_personalized_recommendations",args("mode","private"))));
        waiting("歌曲");AgentConfigStore.testKey="another-account";
        try{pick(form,0);}finally{AgentConfigStore.testKey="mock";}
        check("rejected".equals(status)&&env.playbackChanges==0,"switched-account recommendation wrote");
        check(AgentEvidence.required("从播放队列选几首加入歌单《晚风》").equals(Set.of("playlist")),"queue was a source, not an edit target");
        check(AgentEvidence.required("把歌单《晚风》改名为《30分钟后暂停》").equals(Set.of("playlist")),"title granted timer");
        check(AgentEvidence.required("把歌单《播放》改名为《下一首》").equals(Set.of("playlist")),"title granted playback");
        env.queue.add(songNamed("title","第2首","歌手"));
        turn("收藏播放队列里的《第2首》");check("completed".equals(status)&&env.favorites.get(0).title.equals("第2首"),"title parsed as ordinal");
        env.queue.add(songNamed("title2","The Scientist","Coldplay"));
        turn("收藏播放队列里的《The Scientist》");check("completed".equals(status)&&env.favorites.get(0).sourceId.equals("title2"),"title normalization");
        env.queue.add(songNamed("e1","回声","甲"));
        env.queue.add(songNamed("e2","回声","乙"));
        turn("收藏播放队列里甲的《回声》");check("completed".equals(status)&&env.favorites.get(0).sourceId.equals("e1"),"explicit artist not honored");
        int writes=env.favoriteWrites;
        turn("收藏播放队列里丙的《回声》");check(!"completed".equals(status)&&writes==env.favoriteWrites,"wrong recording saved");
        System.out.println("PASS 155 isolation: changed account, queue-source-only authority, quoted verbs/ordinals, spaced title, explicit artist");
    }
    static Song songNamed(String id,String title,String artist){return new Song("wy",id,title,artist,"","",10000);}
    void interruptedTimer()throws Exception{
        String goal="把队列第4首加入播放队列，再设置30分钟后暂停";
        AgentTask task=new AgentTask(goal);
        AgentLocalState store=new AgentLocalState(ctx);
        // Simulate process death after the confirmed primary write: no provider data,
        // UI token or live catalog reference is available to the restarted runtime.
        JSONObject args=new JSONObject().put("song_refs",new JSONArray().put("song_4")).put("position","next");
        env.agentQueueMove(3,1);
        task.record(AgentTask.QUEUE,new JSONObject(),new JSONObject().put("success",true).put("verified",true),false);
        task.record("add_to_queue",args,new JSONObject().put("success",true).put("verified",true),false);
        store.checkpoint(task.state.put("phase","interrupted"));
        turn("继续上次任务");
        check("completed".equals(status)&&env.writes==1&&env.timerWrites==1&&env.timer==1800000&&events.equals(List.of("set_sleep_timer")),"replayed primary or dropped pending timer");
        turn("继续上次任务");check(env.timerWrites==1&&env.writes==1,"already completed continuation reused");
        System.out.println("PASS 155 explicit restart after verified selection: only pending timer, no write replay");
    }
    void races()throws Exception{
        String queue="把队列第3首加入播放队列，再设置30分钟后暂停";
        turn(queue);waiting("位置");
        env.onEdit=()->env.mode=1;pick(form,0);waiting("变化");
        check(form.labels.size()==1&&form.labels.get(0).startsWith("队尾")&&env.writes+env.timerWrites==0,"shuffle promised next");
        env.mode=0;pick(form,0);waiting("变化");pick(form,(int[])null);
        String lists="把队列第3首加入歌单《晚风》";
        turn(lists);waiting("歌单");env.onEdit=()->env.lists.get(1).songs.add(FakeMusicEnv.song("manual"));pick(form,1);
        waiting("变化");check(env.playlistWrites==0,"changed list overwritten");
        env.onEdit=()->Collections.swap(env.queue,1,2);pick(form,0);
        waiting("变化");check(env.playlistWrites==0&&form.labels.size()==1&&form.labels.get(0).contains("第 3 首 · B"),"stale source recycled");
        pick(form,0);waiting("歌单");pick(form,0);
        check("completed".equals(status)&&env.playlistWrites==1&&env.lists.get(0).songs.get(0).title.equals("B"),"reconfirmation ignored");
        env.queue.add(songNamed("first","回声","甲"));env.queue.add(songNamed("second","回声","乙"));
        turn("收藏播放队列里的《回声》");waiting("歌曲");
        env.onEdit=()->env.queue.remove(env.queue.size()-1);
        pick(form,0);waiting("变化");check(form.labels.size()==1&&env.favoriteWrites==0,"stale form sent or failed to refresh");
        pick(form,0);check("completed".equals(status)&&env.favoriteWrites==1,"single refreshed source failed");
        String anchorGoal="把队列第3首加入《回声》后面，再设置20分钟后暂停";
        env.queue.add(songNamed("second","回声","乙"));
        JSONObject read=fn("get_play_queue",new JSONObject());
        JSONObject add=fn("add_to_queue",new JSONObject().put("song_refs",new JSONArray().put("song_2")).put("position","next"));
        turn(anchorGoal,plan(),calls(read),calls(add));waiting("插入");
        env.queue.remove(env.queue.size()-1);pick(form,0);waiting("变化");
        check(env.writes==0&&env.timerWrites==0&&form.labels.size()==1,"remaining anchor auto-selected");
        pick(form,0);check("completed".equals(status)&&env.writes==1&&env.timerWrites==1&&env.queue.get(env.queue.size()-1).title.equals("B"),"one-anchor retry");
        System.out.println("PASS 155 submit-time races: shuffle, list membership, source slot, one remaining recording/anchor; refreshed forms stay inert");
    }
    void successive()throws Exception{
        env.queue.add(songNamed("a","回声","甲"));env.queue.add(songNamed("b","回声","乙"));
        String goal="把队列第3首加入《回声》后面，同时添加到歌单《晚风》，再设置15分钟后暂停";
        JSONObject read=fn("get_play_queue",new JSONObject());
        JSONObject add=fn("add_to_queue",new JSONObject().put("song_refs",new JSONArray().put("song_3")).put("position","next"));
        JSONObject toList=fn("add_songs_to_playlist",args("playlist","local-b").put("song_refs",new JSONArray().put("song_3")));
        JSONObject timer=fn("set_sleep_timer",new JSONObject().put("minutes",15));
        turn(goal,plan(),calls(read),calls(add,toList,timer));waiting("插入");String id=saved().getString("id");
        pick(form,1);waiting("歌单");check(env.writes==1&&env.playlistWrites+env.timerWrites==0,"first selection replay");
        pick(form,0);check("completed".equals(status)&&env.writes==1&&env.playlistWrites==1&&env.timerWrites==1&&saved().getString("id").equals(id),"same-batch multi-panel resume");
        check(AgentModelClient.requests.size()==3&&saved().getJSONObject("in_flight").length()==0,"provider or pending write leaked");
        System.out.println("PASS 155 two panels in one model batch: anchor → exact playlist → timer, one task and no repeated calls");
    }
    void identicalNames()throws Exception{
        Song one=new Song("wy","studio","午夜","甲","录音室","",10000), two=new Song("wy","live","午夜","甲","现场","",10000);
        check(one.key().equals(two.key()),"fixture no longer has same canonical key");
        env.queue.add(one);env.queue.add(two);
        turn("收藏播放队列里的《午夜》");waiting("歌曲");
        AgentRuntime.ChoiceForm first=form;Collections.swap(env.queue,5,6);pick(first,0);waiting("变化");
        check(env.favoriteWrites==0,"same canonical key hid recording switch");
        pick(form,1);check("completed".equals(status)&&env.favorites.get(0).sourceId.equals("studio"),"recording identity collapsed");
        turn("把队列第3首加入歌单《晚风》");waiting("歌单");
        env.lists.get(1).songs.set(0,new Song("wy","manual","B","歌手","专辑","",180000L));
        pick(form,1);waiting("变化");check(env.playlistWrites==0,"same-key replacement in playlist ignored");
        System.out.println("PASS 155 exact recording identity: canonical-title key collision cannot bypass stale queue or playlist guards");
    }
    void language()throws Exception{
        check(new AgentTask("把队列第3首加入播放队列，再设置一百二十分钟后暂停").requestedTimerMinutes()==120,"timer lost hundreds");
        check(new AgentTask("把队列第3首加入播放队列，再设置二百零五分钟后暂停").requestedTimerMinutes()==205,"timer lost zero");
        check(new AgentTask("把队列第3首加入播放队列，再设置一小时二十分钟后暂停").requestedTimerMinutes()==80,"hour minutes");
        AgentTask unsafe=new AgentTask("把歌单《晚风》改名为《清晨》，不要设置15分钟后暂停");
        check(!unsafe.required.contains("timer"),"negated timer");
        check(!AgentEvidence.permits("remove_songs_from_playlist","","删除歌单《晚风》"),"delete list granted track removal");
        check(!AgentEvidence.permits("delete_playlist","","删除歌单《晚风》中的《幻影》"),"remove track granted whole-list deletion");
        check(!AgentEvidence.permits("add_to_queue","","把播放队列里的第3首加入歌单《晚风》"),"transfer granted queue write");
        check(!AgentEvidence.permits("add_to_queue","","播放队列第3首可以加入歌单《晚风》吗？"),"question granted queue write");
        JSONObject wrong=fn("rename_playlist",args("playlist","local-c").put("new_name","随笔"));
        turn("把歌单随笔改名为新随笔",calls(wrong),calls(wrong));
        check(!"completed".equals(status)&&env.playlistWrites==0,"provider shortened target survived");
        turn("把队列第4首加入播放队列，再设置一百二十分钟后暂停");
        waiting("位置");pick(form,0);
        check("completed".equals(status)&&env.timer==120*60_000&&env.timerWrites==1&&env.writes==1,"wrong applied timer");
        turn("从播放队列里挑几首，放在队尾");waiting("歌曲");pick(form,2,1);
        check("completed".equals(status)&&env.queue.get(3).title.equals("B")&&env.queue.get(4).title.equals("D"),"explicit tail + tap order");
        turn("推荐几首爵士，让我选几首加入歌单《晚风》",calls(fn("get_personalized_recommendations",args("mode","private"))));
        waiting("歌曲");check(form.multiple&&AgentModelClient.requests.size()==1,"fresh suggestions must remain read-only");
        pick(form,1,0);waiting("歌单");pick(form,1);
        check("completed".equals(status)&&env.lists.get(1).songs.get(0).title.equals("Y")&&env.lists.get(1).songs.get(1).title.equals("X")&&env.playlistWrites==1,"new recommendations → playlist");
        turn("把刚刚推荐的前两首加到待播列表");waiting("位置");pick(form,0);
        check("completed".equals(status)&&env.queue.get(1).title.equals("X")&&env.queue.get(2).title.equals("Y")&&AgentModelClient.requests.isEmpty(),"visible recommendations → queue");
        System.out.println("PASS 155 natural input: unambiguous times, no negative or overbroad rights, fresh picks to playlists and visible suggestions to queue");
    }
    interface Scenario {void run(AgentChoiceReplay155 t)throws Exception;}
    public static void main(String[] args)throws Exception{
        for(Scenario scenario:List.<Scenario>of(AgentChoiceReplay155::destination,AgentChoiceReplay155::playlists,AgentChoiceReplay155::provider,
                AgentChoiceReplay155::successive,AgentChoiceReplay155::isolation,AgentChoiceReplay155::races,AgentChoiceReplay155::interruptedTimer,
                AgentChoiceReplay155::identicalNames,AgentChoiceReplay155::language)){
            AgentChoiceReplay155 t=new AgentChoiceReplay155();try{scenario.run(t);}finally{t.rt.shutdown();}
        }
    }
}
