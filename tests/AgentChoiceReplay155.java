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
        int timerWrites;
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
    interface Scenario {void run(AgentChoiceReplay155 t)throws Exception;}
    public static void main(String[] args)throws Exception{
        for(Scenario scenario:List.<Scenario>of(AgentChoiceReplay155::destination,AgentChoiceReplay155::playlists,AgentChoiceReplay155::provider)){
            AgentChoiceReplay155 t=new AgentChoiceReplay155();try{scenario.run(t);}finally{t.rt.shutdown();}
        }
    }
}
