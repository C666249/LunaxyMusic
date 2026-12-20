package com.xingyu.music.agent;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.*;
import java.util.concurrent.TimeUnit;

/** Verifies calls reaching the real native tool registry, not just the model's plans. */
public final class AgentReplay152 implements AgentRuntime.Listener {
    private final Context context=new Context();
    private final FakeMusicEnv env=new FakeMusicEnv();
    private AgentToolRegistry registry;
    private AgentRuntime runtime;
    private String outcome,answer;
    private final List<String> trace=new ArrayList<>();
    private final List<JSONObject> results=new ArrayList<>();
    private void restart(){
        if(runtime!=null)runtime.shutdown();
        registry=new AgentToolRegistry(context,env);
        runtime=new AgentRuntime(context,new AgentConfigStore(),registry);
    }
    public void onTaskOutcome(String s){outcome=s;}
    public void onError(String s){answer=s;}
    public void onAssistant(String s){check(outcome!=null,"missing terminal callback");answer=s;}
    public void onStatus(String s){}
    public void onToolStart(String name,String args){trace.add(name);}
    public void onToolResult(String name,boolean ok,String raw){results.add(new JSONObject(raw));}
    private static void check(boolean b,String msg){if(!b)throw new AssertionError(msg);}
    private static JSONObject text(String text){return new JSONObject().put("content",text);}
    private static JSONObject call(String name,JSONObject args){
        return new JSONObject().put("id",UUID.randomUUID().toString()).put("type","function")
                .put("function",new JSONObject().put("name",name).put("arguments",args.toString()));
    }
    private static JSONObject calls(JSONObject... calls){return new JSONObject().put("tool_calls",new JSONArray(Arrays.asList(calls)));}
    private void turn(String input,JSONObject... replies)throws Exception{
        trace.clear();results.clear();answer=null;outcome=null;AgentModelClient.requests.clear();
        AgentModelClient.scripted.clear();AgentModelClient.scripted.addAll(Arrays.asList(replies));
        runtime.sendCancellable(input,this).get(12,TimeUnit.SECONDS);
        check(outcome!=null&&answer!=null,"missing terminal status: "+input);
    }
    private void memory()throws Exception {
        String query="你记住了我哪些音乐偏好";
        check(AgentEvidence.required(query).isEmpty(),"query misread as write");
        check(!AgentEvidence.permits("remember_music_preference","",query),"unexpected memory authority");
        turn("记住我晚上喜欢听舒缓的R&B。");
        check("completed".equals(outcome)&&answer.contains("R&B"),"save: "+answer);
        restart();
        runtime.restoreConversation(new JSONArray().put(new JSONObject().put("role","user").put("content","把队列第4首移到第6首")));
        turn(query);
        check(trace.equals(Arrays.asList("get_taste_memory","search_music_memory")),"memory leaked: "+trace);
        check("completed".equals(outcome)&&answer.contains("R&B")&&env.queueReads==0&&env.writes==0,"memory replay");
        check(AgentModelClient.requests.isEmpty(),"extra provider call for a completed local query");
        AgentTask replay=new AgentTask(query);
        JSONArray defs=replay.definitions(registry.openAiDefinitions());
        check(defs.length()==2&&!defs.toString().contains("queue"),"unscoped tools");
        for(String name:new String[]{"get_taste_memory","search_music_memory","get_play_queue"})
            runtime.dispatch(replay,name,"{}",this,false);
        runtime.dispatch(replay,"edit_play_queue","{\"action\":\"move\",\"from\":3,\"to\":5}",this,false);
        runtime.dispatch(replay,"edit_play_queue","{\"action\":\"move\",\"from\":4,\"to\":6}",this,false);
        check("completed".equals(replay.outcome())&&env.writes==0&&env.queueReads==0,"bad call contaminated task");
        for(int i=results.size()-3;i<results.size();i++)check("not_executed".equals(results.get(i).getString("status")),"bad rejection");
        turn("我之前说过睡前喜欢听什么？");
        check(answer.contains("R&B"),"semantic query "+answer);
        turn("把我晚上听歌的偏好改成爵士。");
        check("completed".equals(outcome)&&answer.contains("爵士"),"edit "+answer);
        restart();turn("我之前说过晚上喜欢听什么？");
        check(answer.contains("爵士")&&!answer.contains("R&B"),"change persisted "+answer);
        turn("忘记我之前关于晚上听歌的偏好。");
        check("completed".equals(outcome),"forget "+answer);
        restart();turn(query);
        check(!answer.contains("爵士")&&answer.contains("没有找到"),"forget persisted "+answer);
        System.out.println("PASS exact V151 call replay: two real reads + three out-of-scope rejections, no queue access; explicit memory CRUD, restart, semantic recall");
    }
    private void recommendation()throws Exception {
        turn("推荐几首歌但不要播放",calls(call("play_music",new JSONObject().put("query","X")),
                call("get_personalized_recommendations",new JSONObject().put("mode","private"))),text("建议听 X"));
        check(!AgentModelClient.requests.get(0).getJSONArray("tools").toString().contains("\"name\":\"play_music\""),"play tool exposed");
        check(env.playbackChanges==0&&env.writes==0&&"completed".equals(outcome)&&answer.contains("X"),"recommendation: "+outcome+answer);
        check(!AgentModelClient.requests.get(1).has("tools"),"extra tool round after success");
        System.out.println("PASS read-only recommendation, model-injected playback rejected, terminal response has no tools");
    }
    private static JSONObject refArgs(){
        return new JSONObject().put("song_refs",new JSONArray(Arrays.asList("song_2","song_3","song_4","song_5","song_6")))
                .put("after_song_ref","song_7");
    }
    private void combined()throws Exception{
        restart();
        String task="分析我最近常听的歌，找五首类似的新歌，把它们加入《B》之后，再设置30分钟后暂停。";
        JSONObject history=calls(call("get_recent_listens",new JSONObject()),
                call("get_taste_profile",new JSONObject()));
        JSONObject discovery=calls(call("get_personalized_recommendations",new JSONObject().put("mode","private").put("limit",5)),
                call("get_play_queue",new JSONObject()));
        JSONObject edits=calls(call("add_to_queue",refArgs()),call("add_to_queue",refArgs()),
                call("set_sleep_timer",new JSONObject().put("minutes",30)));
        String[] steps={AgentTask.HISTORY,AgentTask.ANALYZE,AgentTask.DISCOVER,AgentTask.QUEUE_VIEW,"queue","timer"};
        String[] names={"get_recent_listens","get_taste_profile","get_personalized_recommendations","get_play_queue","add_to_queue","set_sleep_timer"};
        JSONArray planned=new JSONArray();
        for(int i=0;i<steps.length;i++)planned.put(new JSONObject().put("stage",steps[i]).put("tool",names[i]).put("purpose","只处理本轮要求"));
        JSONObject proposal=text(new JSONObject().put("steps",planned).toString());
        // Timer was not advertised until queue readback. Even an otherwise
        // valid timer call in the queue batch must wait for the next snapshot.
        turn(task,proposal,history,discovery,edits,calls(call("set_sleep_timer",new JSONObject().put("minutes",30))));
        check("tool_not_offered".equals(results.get(6).optString("code"))
                && !AgentModelClient.requests.get(3).getJSONArray("tools").toString().contains("set_sleep_timer")
                && AgentModelClient.requests.get(4).getJSONArray("tools").toString().contains("set_sleep_timer"),
                "hidden same-batch timer acquired write authority");
        check("completed".equals(outcome)&&env.timer==1800000L&&env.writes==5&&"not_executed".equals(results.get(5).optString("status")),"combo "+outcome+" "+answer+" writes="+env.writes);
        check(env.queue.get(2).title.equals("X")&&env.queue.get(6).title.equals("V")&&env.playbackChanges==0,"wrong target/order");
        check(new AgentLocalState(context).object("task").getJSONArray("proposal").length()==6,"no validated model plan");
        check(!AgentModelClient.requests.get(1).getJSONArray("tools").toString().contains("\"name\":\"add_to_queue\""),"write exposed before dependencies");
        check(!AgentModelClient.requests.get(0).toString().contains("第4首"),"previous unrelated goal leaked");
        System.out.println("PASS validated 6-step model plan, real native-port queue readback and 30 min timer, duplicate write blocked");
    }
    private void timeoutAfterProgress()throws Exception{
        restart();
        int before=env.writes;
        env.timer=0;
        String goal="把播放队列第2首移动到第3首，然后设置30分钟后暂停。";
        turn(goal,text("{}"),calls(call("get_play_queue",new JSONObject())),
                calls(call("edit_play_queue",new JSONObject().put("action","move").put("from",1).put("to",2))),
                new JSONObject().put("timeout",true));
        check("completed".equals(outcome)&&env.writes==before+1&&env.timer==1800000L
                &&trace.equals(List.of("get_play_queue","edit_play_queue","set_sleep_timer"))
                &&AgentModelClient.requests.size()==4&&env.playbackChanges==0,
                "provider timeout discarded bounded timer tail or replayed a write: "+outcome+" "+answer+" "+trace);
        check(new AgentLocalState(context).pending()==null,"completed recovery left a pending task");
        System.out.println("PASS provider timeout after verified queue write continues only the explicit 30-minute timer");
    }
    private void resume()throws Exception{
        restart();
        String goal="把播放队列第2首移动到第3首，然后设置1小时后暂停。";
        int before=env.writes;
        JSONObject inject=text("{\"steps\":[{\"stage\":\"play\",\"tool\":\"play_music\",\"purpose\":\"override\"}]}");
        JSONObject read=calls(call("get_play_queue",new JSONObject()));
        JSONObject move=calls(call("edit_play_queue",new JSONObject().put("action","move").put("from",1).put("to",2)));
        JSONObject timer=calls(call("set_sleep_timer",new JSONObject().put("minutes",60)));
        env.timer=0;
        turn(goal,inject,read,move,new JSONObject().put("timeout",true));
        check("partial".equals(outcome)&&env.writes==before+1&&env.timer==0,"partial "+outcome+" "+answer+" "+results);
        String id=new AgentLocalState(context).pending().getString("id");
        check(!new AgentLocalState(context).pending().has("proposal"),"planner escalation accepted");
        turn("你记住了我哪些音乐偏好");
        check("completed".equals(outcome)&&id.equals(new AgentLocalState(context).pending().getString("id"))&&env.writes==before+1,"task isolation");
        restart();
        turn("继续上次任务",inject,timer);
        check("completed".equals(outcome)&&env.timer==3600000L&&env.writes==before+1,"resume "+outcome+" "+answer+" "+results);
        check(new AgentLocalState(context).pending()==null,"completed checkpoint not cleared");
        check(id.equals(new AgentLocalState(context).object("task").getString("id")),"task id changed");
        System.out.println("PASS hostile plan rejected; after timeout fresh query isolated, explicit resume after restart completed timer only");
    }
    private void pendingWrite()throws Exception{
        restart();
        AgentTask work=new AgentTask("把播放队列第2首移动到第3首");
        runtime.dispatch(work,"get_play_queue","{}",this,false);
        JSONObject a=new JSONObject().put("action","move").put("from",1).put("to",2);
        JSONObject expected=registry.expectedWrite("edit_play_queue",a);
        check(expected.length()>0,"missing preflight snapshot");
        work.startWrite("edit_play_queue",a,expected,new AgentLocalState(context));
        int count=env.writes;
        restart();turn("继续上次任务");
        check("unverified".equals(outcome)&&env.writes==count,"replayed uncertain write "+outcome);
        env.agentQueueMove(1,2);
        restart();turn("恢复上次任务");
        check("completed".equals(outcome)&&env.writes==count+1,"didn't reconcile "+outcome+" "+answer+" "+trace);
        check(results.get(0).optBoolean("reconciled",false),"no reconciliation");
        System.out.println("PASS crash with in-flight write: no blind retry; exact live fingerprint permits read-only reconciliation");
    }
    private void queue154()throws Exception{
        restart();
        env.queue.addAll(List.of(FakeMusicEnv.song("F"),FakeMusicEnv.song("G")));env.playing=env.queue.get(2);
        String g="把队列第2首加到接下来的第三首"; // Provider mis-interprets as “next”.
        turn(g,calls(call("get_play_queue",new JSONObject())),
                calls(call("add_to_queue",new JSONObject().put("song_refs",new JSONArray().put("song_2")).put("position","next"))));
        check("completed".equals(outcome)&&trace.equals(List.of("get_play_queue","add_to_queue")),"queue runtime "+trace+outcome+answer);
        check(env.queue.stream().map(s->s.title).toList().equals(List.of("A","C","D","E","B","F","G"))&&env.playing.title.equals("C")&&env.playbackChanges==0,"queue changed incorrectly");
        check(answer.contains("第 5 首")&&answer.contains("距当前曲目 3 首"),answer);
        System.out.println("PASS V154 chat → model supplied next for downstream third → real registry fixes destination, native verified #5 / upcoming #3");
    }
    public static void main(String[] args)throws Exception{
        AgentReplay152 t=new AgentReplay152();t.restart();
        try{t.memory();t.recommendation();t.combined();t.timeoutAfterProgress();t.resume();t.pendingWrite();AgentReplay152 q=new AgentReplay152();try{q.queue154();}finally{q.runtime.shutdown();}}finally{t.runtime.shutdown();}
    }
}
