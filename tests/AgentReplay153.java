package com.xingyu.music.agent;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.*;
import java.util.concurrent.TimeUnit;

/** Verifies calls reaching the real native tool registry, not just the model's plans. */
public final class AgentReplay153 implements AgentRuntime.Listener {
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
    private void queues()throws Exception{
        for(int i=6;i<=21;i++)env.queue.add(FakeMusicEnv.song("曲目"+i));
        JSONObject read=call("get_play_queue",new JSONObject());
        for(String q:new String[]{"我当前的播放列表里有啥","播放队列","现在播放列表里都有啥歌"}){
            turn(q,calls(read,call("play_music",new JSONObject().put("query","X"))),text("模型写了不同的顺序"));
            check(outcome.equals("completed")&&answer.contains("18. **曲目18**")&&env.playbackChanges==0,"read "+q+outcome+answer);
            if("播放队列".equals(q)){
                check(AgentModelClient.requests.isEmpty()&&trace.equals(List.of("get_play_queue")),"direct read only");
                continue;
            }
            check(!AgentModelClient.requests.get(0).getJSONArray("tools").toString().contains("play_music"),"play exposed "+q);
        }
        int n=0;
        for(String q:new String[]{"播放第十八首","播放列表里的第十八首，播放","帮我放第１８首","切到当前队列第 18 首","第十八首，播放"}){
            turn(q);
            check(trace.equals(List.of("get_play_queue","edit_play_queue"))&&env.playbackChanges==++n&&env.searchCalls==0,"ordinal "+q+trace+answer);
            check(env.playing==env.queue.get(17)&&answer.contains("曲目18")&&outcome.equals("completed"),q+outcome+answer);
        }
        turn("播放第99首");
        check(outcome.equals("waiting_confirmation")&&env.playbackChanges==n,"out of range");
        env.onEdit=()->Collections.swap(env.queue,0,17);
        turn("播放第十八首");
        check(!outcome.equals("completed")&&env.playbackChanges==n,"race");
        turn("播放第十八首");
        check(outcome.equals("waiting_confirmation")&&env.playbackChanges==n,"stale queue");
        System.out.println("PASS V153 queue noun vs action, injected playback blocked, 5 ordinal phrasings, range and reorder races, no catalog access");
    }
    private void recommend()throws Exception{
        turn("推荐几首歌但不要播放",calls(call("get_personalized_recommendations",new JSONObject().put("mode","private"))),text("已重新收藏前5首"));
        check(outcome.equals("completed")&&answer.contains("1. **X**")&&!answer.contains("收藏"),"untrusted order "+answer);
    }
    private void favorites()throws Exception{
        restart();recommend();
        int plays=env.playbackChanges;
        turn("把前两首保存到收藏",text("已收藏了五首"));
        check(trace.equals(List.of("get_favorites","add_to_favorites"))&&outcome.equals("completed")&&env.favoriteWrites==1,"first save "+trace+answer);
        check(env.favorites.equals(env.discoveries.subList(0,2))&&answer.contains("新增 2 首"),"wrong order");
        turn("保存前五首到收藏");
        check(outcome.equals("completed")&&env.favoriteWrites==2&&env.favorites.size()==5&&answer.contains("新增 3 首"),"expand "+answer);
        turn("把刚推荐的前 5 首存进我的收藏吧");
        check(outcome.equals("completed")&&env.favoriteWrites==2&&answer.contains("原有 5 首"),"duplicate "+answer);
        turn("收藏里没呀",text("让我检查一下收藏列表"));
        check(trace.equals(List.of("get_favorites"))&&answer.contains("都在本机收藏")&&env.favoriteWrites==2,"check "+trace+answer);
        env.favorites.remove(0);
        turn("我怎么没看到收藏");
        check(answer.contains("没有找齐")&&env.favoriteWrites==2,"stale favorite "+answer);
        turn("保存前六首到收藏");
        check(outcome.equals("waiting_confirmation")&&env.favoriteWrites==2,"partial set");
        turn("别把前两首保存到收藏", text("已重新收藏前5首"));
        check(!outcome.equals("completed")&&env.favoriteWrites==2&&!answer.contains("已重新收藏"),"false green "+answer);
        turn("这是真的吗",text("让我检查一下收藏列表"));
        check(outcome.equals("failed")&&!answer.contains("让我检查"),"promise without evidence "+answer);
        recommend();
        runtime.restoreConversation(new JSONArray().put(text("1. X 2. Y")));
        turn("保存前5首到收藏");
        check(outcome.equals("waiting_confirmation")&&env.favoriteWrites==2,"cross-session reference");
        check(env.playbackChanges==plays&&env.playlistWrites==0,"favorites touched queue/playlist");
        System.out.println("PASS V153 explicit recommendations→2→5→duplicate, read correction, missing result, fabricated claims and session isolation");
    }
    private void named()throws Exception{
        restart();recommend();env.favorites.clear();
        String goal="请把上面《Y》和《X》加到我的收藏";
        turn(goal,calls(call("add_to_favorites",new JSONObject().put("song_refs",new JSONArray(List.of("song_4","song_1"))))));
        check(!outcome.equals("completed")&&env.favorites.isEmpty(),"forged ref "+answer);
        turn(goal,calls(call("add_to_favorites",new JSONObject().put("song_refs",new JSONArray(List.of("song_2","song_1"))))));
        check(outcome.equals("completed")&&env.favorites.get(0).title.equals("Y")&&env.favorites.get(1).title.equals("X"),"named "+trace+answer);
        env.discardFavorites=true;
        turn("保存前五首到收藏");
        check(outcome.equals("unverified")&&env.favorites.size()==2,"false success "+outcome+answer);
        int count=env.favoriteWrites;
        restart();turn("继续上次任务");
        check(outcome.equals("unverified")&&env.favoriteWrites==count,"blind retry "+outcome+answer);
        env.favorites.clear();env.favorites.addAll(env.discoveries);
        turn("继续上次任务");
        check(outcome.equals("completed")&&env.favoriteWrites==count,"reconcile "+outcome+answer);
        System.out.println("PASS V153 typed provider selection, wrong refs rejected, missing readback unverified, restart reconciles favorites without retry");
    }
    private void semanticQueueRead()throws Exception{
        restart();
        int reads=env.queueReads,writes=env.writes,plays=env.playbackChanges;
        String question="接下来排着哪些歌？";
        String goal="我先保持原样。"+question+"列出来就好，别动顺序。";
        check(new AgentTask(goal).required.isEmpty(),"test must reach unclassified semantic route");
        JSONObject args=new JSONObject().put("route","upcoming_queue").put("question",question);
        JSONObject proposal=call("classify_upcoming_queue_read",args);
        AgentConfigStore.testBaseUrl="https://apihub.agnes-ai.com/v1";
        AgentConfigStore.testModel="agnes-3.0-flash";
        try{
        List<com.xingyu.music.model.Song> order=List.copyOf(env.queue);
        turn(goal,calls(proposal));
        JSONArray offered=AgentModelClient.requests.get(0).getJSONArray("tools");
        check(offered.length()==1&&offered.toString().contains("classify_upcoming_queue_read")
                &&"classify_upcoming_queue_read".equals(AgentModelClient.requests.get(0).getJSONObject("tool_choice")
                        .getJSONObject("function").getString("name"))
                &&AgentModelClient.requests.get(0).getJSONArray("messages").length()==2
                &&!offered.toString().contains("edit_play_queue")&&AgentModelClient.requests.size()==1,
                "semantic route must expose exactly one proposal; do not serialize queue back to model");
        check("completed".equals(outcome)&&trace.equals(List.of("get_play_queue"))
                &&answer.contains("1. **B**")&&!answer.contains("**A**")
                &&env.queueReads==reads+1&&env.queue.equals(order)&&env.writes==writes&&env.playbackChanges==plays,
                "semantic queue query was ungrounded, wrong, or changed the player: "+answer);
        reads=env.queueReads;
        turn(goal,calls(proposal,call("edit_play_queue",new JSONObject().put("action","move").put("from",1).put("to",2))));
        check("failed".equals(outcome)&&trace.isEmpty()&&env.queueReads==reads&&env.queue.equals(order),"mixed proposal batch");
        turn(goal,calls(call("classify_upcoming_queue_read",new JSONObject().put("route","upcoming_queue").put("question","还有别的歌吗？"))));
        check("failed".equals(outcome)&&trace.isEmpty()&&env.queueReads==reads,"fabricated quote");
        JSONObject none=call("classify_upcoming_queue_read",new JSONObject().put("route","none").put("question",""));
        turn("什么歌属于蓝调？",calls(none),text("《Hoochie Coochie Man》常被视为经典蓝调。"));
        check("answered".equals(outcome)&&trace.isEmpty()&&env.queueReads==reads&&AgentModelClient.requests.size()==2
                &&!AgentModelClient.requests.get(1).has("tools"),"negative classifier incorrectly read the queue or blocked ordinary chat");
        turn(goal,text("这里是我想象中的待播队列。"));
        check("failed".equals(outcome)&&trace.isEmpty()&&env.queueReads==reads&&AgentModelClient.requests.size()==1,
                "missing required call accepted prose or retried");
        turn(goal,new JSONObject().put("timeout",true));
        check("failed".equals(outcome)&&trace.isEmpty()&&env.queueReads==reads&&AgentModelClient.requests.size()==1,
                "classifier transport timeout was not bounded");
        }finally{AgentConfigStore.testBaseUrl="mock://local";AgentConfigStore.testModel="test";}
        System.out.println("PASS semantic upcoming read: exact phone paraphrase, native upcoming-only rows, no mutator scope, no queue rows returned to model");
    }
    public static void main(String[] args)throws Exception{
        AgentReplay153 t=new AgentReplay153();t.restart();
        try{t.semanticQueueRead();t.queues();t.favorites();t.named();}finally{t.runtime.shutdown();}
    }
}
