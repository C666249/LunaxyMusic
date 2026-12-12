package com.xingyu.music.agent;

import android.content.Context;
import com.xingyu.music.model.Song;
import org.json.*;
import java.util.*;
import java.util.concurrent.TimeUnit;

/** Provider transport and playback device are fixtures. Production selection, task FSM,
 * staleness, native registry, accounting and crash-safe journal all run unchanged. */
public final class AgentChoiceReplay154 implements AgentRuntime.Listener {
    final Context ctx=new Context();final FakeMusicEnv env=new FakeMusicEnv();
    final AgentRuntime rt=new AgentRuntime(ctx,new AgentConfigStore(),new AgentToolRegistry(ctx,env));
    AgentRuntime.ChoiceForm form;String status,answer;final List<String> events=new ArrayList<>();
    public void onChoice(AgentRuntime.ChoiceForm f){form=f;}
    public void onStatus(String s){}
    public void onToolStart(String t,String a){events.add(t);}
    public void onToolResult(String t,boolean ok,String p){}
    public void onTaskOutcome(String s){status=s;}
    public void onAssistant(String s){answer=s;}
    public void onError(String s){answer=s;}
    static void check(boolean v,String msg){if(!v)throw new AssertionError(msg);}
    void turn(String goal)throws Exception{status=null;answer=null;form=null;events.clear();
        rt.sendCancellable(goal,this).get(10,TimeUnit.SECONDS);}
    void choose(AgentRuntime.ChoiceForm f,int...rows)throws Exception{form=null;status=null;
        rt.choose(f,rows,this).get(10,TimeUnit.SECONDS);}
    JSONObject tool(String name,JSONObject args)throws Exception{
        return new JSONObject().put("tool_calls",new JSONArray().put(new JSONObject().put("id",UUID.randomUUID().toString()).put("type","function")
                .put("function",new JSONObject().put("name",name).put("arguments",args.toString()))));
    }
    void recommendations()throws Exception{
        AgentModelClient.requests.clear();int plays=env.playbackChanges,writes=env.favoriteWrites;
        AgentModelClient.scripted.add(tool("get_personalized_recommendations",new JSONObject().put("mode","private").put("style","爵士").put("limit",4)));
        turn("推荐几首爵士给我选，不要播放");
        check(status.equals("waiting_confirmation")&&form!=null&&form.title.contains("详情")&&!form.multiple&&env.playbackChanges==plays,"read-only offer "+answer);
        check(!AgentModelClient.requests.get(0).getJSONArray("tools").toString().contains("play_music"),"discovery exposed write");
        choose(form,1);check(status.equals("completed")&&answer.contains("《Y》")&&env.playbackChanges==plays&&env.favoriteWrites==writes,"inspection wrote "+answer);
        AgentModelClient.scripted.add(tool("get_personalized_recommendations",new JSONObject().put("mode","private")));
        turn("推荐几首歌让我选一首播放");check(form!=null&&env.playbackChanges==plays,"played before selection");choose(form,2);
        check(status.equals("completed")&&env.playbackChanges==plays+1&&env.playing.key().equals(env.discoveries.get(2).key()),"play approved recommendation "+answer);
        AgentModelClient.scripted.add(tool("play_music",new JSONObject().put("query","X")));
        turn("推荐几首歌让我选一首播放");check(form==null&&env.playbackChanges==plays+1,"provider injected play");
        System.out.println("PASS fresh recommendation panel: scoped style/limit discovery, inert inspection, select-to-play, injected model write rejected");
    }
    void anchors()throws Exception{
        Song a=new Song("wy","s1","回声","甲","录音","",140000),b=new Song("wy","s2","回声","乙","现场","",150000);
        env.queue.add(a);env.queue.add(b);
        String goal="把队列第2首加入《回声》后面，再设置30分钟后暂停";
        AgentModelClient.scripted.add(new JSONObject().put("content","{}"));
        AgentModelClient.scripted.add(tool("get_play_queue",new JSONObject()));
        AgentModelClient.scripted.add(tool("add_to_queue",new JSONObject().put("song_refs",new JSONArray().put("song_2")).put("position","next")));
        turn(goal);check(form!=null&&form.title.contains("插入")&&form.labels.size()==2&&env.writes==0&&env.timer==0,"anchor form "+status+answer+events);
        AgentRuntime.ChoiceForm old=form;choose(old,1);
        check(status.equals("completed")&&env.queue.get(env.queue.size()-1).title.equals("B")&&env.timer==30*60000L,"anchor+timer "+status+answer+" / "+env.timer+" / "+events);
        int committed=env.writes;choose(old,0);check(status.equals("rejected")&&env.writes==committed,"anchor replay");
        System.out.println("PASS ambiguous anchor via real runtime dialog and single confirmed commit, explicit remaining timer verified, repeat rejected");
    }
    void run()throws Exception{
        String prompt="收藏播放队列里的《回声》";
        Song a=new Song("wy","s1","回声","甲","现场","",120000),b=new Song("wy","s2","回声","乙","录音室","",120000);
        env.queue.add(a);env.queue.add(b);
        turn(prompt);check(form!=null&&!form.multiple&&form.labels.size()==2&&form.labels.get(1).contains("第 7 首 · 回声 · 乙"),"ambiguous "+status+answer);
        check(status.equals("waiting_confirmation")&&env.favoriteWrites==0&&AgentModelClient.requests.isEmpty(),"premature mutation");
        AgentRuntime.ChoiceForm first=form;
        choose(first,1);check(status.equals("completed")&&env.favorites.equals(List.of(b))&&env.favoriteWrites==1,"wrong song "+status+answer);
        choose(first,0);check(status.equals("rejected")&&env.favoriteWrites==1,"second tap");
        turn(prompt);choose(form,(int[])null);check(status.equals("cancelled")&&env.favoriteWrites==1,"cancel");
        turn(prompt);AgentRuntime.ChoiceForm old=form;Collections.swap(env.queue,1,2);
        choose(old,0);check(!status.equals("completed")&&env.favoriteWrites==1,"stale order "+status+answer);
        turn(prompt);old=form;rt.restoreConversation(new JSONArray());choose(old,0);
        check(status.equals("rejected")&&env.favoriteWrites==1,"session switch");
        turn("从播放队列选几首收藏");check(form!=null&&form.multiple&&form.labels.size()==7,"multi form "+status+answer);
        old=form;choose(old,2,4);check(status.equals("completed")&&env.favorites.subList(0,2).equals(List.of(env.queue.get(2),env.queue.get(4))),"multi commit "+status+answer);
        int writes=env.favoriteWrites;
        turn("从播放队列选几首收藏");old=form;env.onEdit=rt::invalidateChoices;choose(old,0,1);
        check(!status.equals("completed")&&env.favoriteWrites==writes,"close during native commit "+answer);
        turn("播放我队列里的《回声》");check(form!=null&&env.playbackChanges==0,"ambiguous play "+status+answer);choose(form,1);
        check(status.equals("completed")&&env.playing==b&&env.playbackChanges==1,"play chosen "+answer);
        turn("播放第2首");check(form==null&&status.equals("completed")&&env.playing==env.queue.get(1),"no extra confirmation "+answer);
        turn("从播放队列选一首播放");old=form;
        turn("播放第3首");choose(old,2);check(status.equals("rejected")&&env.playbackChanges==3,"new turn invalidates");
        turn("从播放队列选一首播放");choose(form,0,1);check(status.equals("rejected")&&env.playbackChanges==3,"forged multi");
        turn("从播放队列选一首播放");choose(form,999);check(status.equals("rejected")&&env.playbackChanges==3,"forged option");
        check(AgentModelClient.requests.isEmpty(),"local choice used network");
        System.out.println("PASS composer choice runtime: duplicate artists, verified favorite/play, multi-select, stale order, cancellation, double taps, session/new turn invalidation, close inside native commit, forged rows, unambiguous direct; zero model calls");
    }
    public static void main(String[] a)throws Exception{AgentChoiceReplay154 t=new AgentChoiceReplay154();try{t.run();t.recommendations();}finally{t.rt.shutdown();}AgentChoiceReplay154 anchors=new AgentChoiceReplay154();try{anchors.anchors();}finally{anchors.rt.shutdown();}}
}
