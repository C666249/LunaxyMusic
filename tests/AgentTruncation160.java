package com.xingyu.music.agent;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.List;
import java.util.concurrent.*;
import static com.xingyu.music.agent.AgentNativeWire157.*;

/** Real runtime, strict JSON/SSE decoder, registry and checkpoint code. The only
 * stand-ins are the V157 mock HTTPS endpoint, Android context and music ports. */
final class AgentTruncation160 {
    static final String SEARCH="搜一搜曲库里的月光", CHAT="介绍一下节奏与布鲁斯";
    static final String OLD="old-turn-must-not-leak", CUT="do-not-replay-me";
    final AgentNativeWire157 t=new AgentNativeWire157();
    JSONObject saved(){return new AgentLocalState(t.context).object("task");}
    static JSONObject search(){return fn("read",AgentTask.LOOKUP,"{\"query\":\"月光🎵\",\"limit\":2}");}
    static void cut(boolean stream){
        // A syntactically valid call before a broken one is not a partial success.
        JSONObject m=message(search().put("index",0),timer("forbidden").put("index",1),
                fn("tail",AgentTask.LOOKUP,"{\"query\":\""+CUT).put("index",2))
                .put("reasoning_content",CUT).put("content",CUT);
        if(stream)sse(event(m,"length")+"data: {\"choices\":[],\"usage\":{\"total_tokens\":2700}}\n\n"+DONE);
        else json(envelope(m,"length").put("usage",new JSONObject().put("completion_tokens",1800)));
    }
    void checkPosts(int count){
        expect(script.isEmpty()&&bodies.size()==count,"POST count "+bodies.size()+", pending "+script.size());
        expect(!bodies.toString().contains(CUT)&&!saved().toString().contains(CUT)&&!String.valueOf(t.answer).contains(CUT),
                "cut fragment persisted, replayed or displayed");
        expect(t.env.playbackChanges==0&&t.env.playlistWrites==0&&t.env.favoriteWrites==0&&t.env.writes==0
                &&t.env.timer==0&&t.env.playing==t.env.queue.get(0),"unexpected side effect");
    }
    void compact(String goal,int max){
        checkPosts(2);
        JSONObject a=bodies.get(0),b=bodies.get(1);
        JSONArray m=b.getJSONArray("messages");
        expect(m.length()==2&&"system".equals(m.getJSONObject(0).getString("role"))
                &&"user".equals(m.getJSONObject(1).getString("role"))&&goal.equals(m.getJSONObject(1).getString("content"))
                &&!m.toString().contains(OLD)&&b.toString().length()<a.toString().length(),"not compact or fresh");
        expect(destinations.get(0).equals(destinations.get(1))&&a.getString("model").equals(b.getString("model"))
                &&a.getInt("max_tokens")==max&&b.getInt("max_tokens")==max
                &&a.getBoolean("stream")==b.getBoolean("stream"),"provider/budget drift");
    }
    void plain()throws Exception{
        t.deep(false);reset();
        t.runtime.restoreConversation(new JSONArray().put(new JSONObject().put("role","user").put("content",OLD))
                .put(text("已给你设置了定时暂停")));
        json(envelope(text(CUT),"length"));json(envelope(text("节奏与布鲁斯通常简称 R&B。"),"stop"));t.turn(CHAT);
        compact(CHAT,1400);
        expect(bodies.get(0).getJSONArray("messages").toString().contains(OLD)
                &&!bodies.get(0).has("tools")&&!bodies.get(1).has("tools")
                &&"answered".equals(t.status)&&t.answer.contains("R&B")&&t.tools.isEmpty(),"text-only recovery");
        for(JSONObject next:List.of(text("已经帮你设置了睡眠定时。"),
                text("{\"kind\":\"intent\",\"action\":\"preferences\"}"),message(timer("inject")))){
            reset();json(envelope(text(CUT),"length"));json(envelope(next,next.has("tool_calls")?"tool_calls":"stop"));
            t.turn("我钟意怎样的曲风");checkPosts(2);
            expect(t.tools.isEmpty()&&"failed".equals(t.status),"text retry escalated to action: "+t.answer);
        }
        System.out.println("PASS 160 text-only retry strips history, rejects imaginary success, intents and tool injection");
    }
    void reads()throws Exception{
        for(boolean stream:new boolean[]{false,true}){
            int previous=t.env.searchCalls;
            t.deep(stream);reset();cut(stream);
            if(stream)sse(event(message(search().put("index",0)),"tool_calls")+DONE);
            else json(envelope(message(search()),"tool_calls"));
            t.turn(SEARCH);compact(SEARCH,1800);
            expect(t.env.searchCalls==previous+1&&t.tools.equals(List.of(AgentTask.LOOKUP))
                    &&"completed".equals(t.status)&&t.answer.contains("1. **X**")&&t.answer.contains("2. **Y**")
                    &&!t.answer.contains("3. **Z**")&&saved().getInt("calls")==1
                    &&"done".equals(saved().getString("phase")),"read must dispatch only the replacement: "+t.answer);
            expect(bodies.get(0).getBoolean("stream")==stream&&bodies.get(0).getJSONArray("tools")
                    .similar(bodies.get(1).getJSONArray("tools")),"changed search scope");
        }
        // A task that has extra auxiliary reads may not get them in its compact retry.
        t.deep(false);reset();cut(false);
        json(envelope(message(fn("rec",AgentTask.REC,"{\"mode\":\"private\"}")),"tool_calls"));
        t.turn("推荐一些好听的音乐但不要播放");checkPosts(2);
        JSONArray offered=bodies.get(1).getJSONArray("tools");
        expect(offered.length()<bodies.get(0).getJSONArray("tools").length()&&!offered.toString().contains(AgentTask.MEMORY)
                &&"completed".equals(t.status)&&t.tools.equals(List.of(AgentTask.REC)),"narrow read scope: "+t.answer);
        System.out.println("PASS 160 Agnes JSON + DeepSeek SSE (3-byte chunks), no accepted prefix, one scoped verified read, two POSTs, no summary POST");
    }
    void inertRead(int count)throws Exception{
        int before=t.env.searchCalls;
        t.turn(SEARCH);checkPosts(count);
        expect(t.env.searchCalls==before&&"failed".equals(t.status)&&saved().getJSONObject("in_flight").length()==0,
                "retry leaked action or false success: "+t.answer);
    }
    void boundaries()throws Exception{
        t.deep(false);
        for(boolean stream:new boolean[]{false,true}){
            t.deep(stream);reset();cut(stream);cut(stream);inertRead(2);
            expect(t.tools.isEmpty()&&t.answer.contains("仍被截断"),"repeat length");
            reset();cut(stream);t.turn(TIMER_GOAL);checkPosts(1);
            expect(t.tools.isEmpty()&&"failed".equals(t.status),"retried write");
        }
        t.deep(false);
        for(int code:new int[]{415,-1,503,429}){
            reset();cut(false);http(code);inertRead(2);
        }
        for(int code:new int[]{415,-1}){
            reset();http(code);cut(false);inertRead(2);
        }
        for(JSONObject next:List.of(message(timer("w")),message(search(),timer("mixed")),message(search(),search().put("id","dup")),
                message(fn("invalid",AgentTask.LOOKUP,"{\"query\":1}")),message(fn("bad",AgentTask.LOOKUP,"{")),
                text("我已经帮你播放了。"))){
            reset();cut(false);json(envelope(next,next.has("tool_calls")?"tool_calls":"stop"));inertRead(2);
        }
        reset();json(envelope(text(CUT),"content_filter"));inertRead(1);
        reset();cut(false);t.turn("搜刚才那首");checkPosts(1);
        expect("failed".equals(t.status),"lost historical referent");
        t.deep(true);reset();sse(event(text(CUT),"length"));inertRead(1); // no [DONE]
        System.out.println("PASS 160 repeated truncation, timeout/HTTP fallback stacking, writes, content filter, SSE missing DONE, ambiguous context and malformed retries fail closed");
    }
    void cancelled()throws Exception{
        t.deep(false);
        for(boolean changeAccount:new boolean[]{true,false}){
            reset();cut(false);
            final CountDownLatch retry=new CountDownLatch(1),block=new CountDownLatch(1);
            AgentRuntime.Listener listener=new AgentRuntime.Listener(){
                public void onStatus(String s){
                    if(!s.contains("精简重试"))return;
                    retry.countDown();
                    if(changeAccount)t.deep(true);
                    else try{block.await(5,TimeUnit.SECONDS);}catch(InterruptedException e){Thread.currentThread().interrupt();}
                }
                public void onToolStart(String tool,String args){throw new AssertionError(tool);}
                public void onToolResult(String tool,boolean success,String raw){throw new AssertionError(tool);}
                public void onAssistant(String answer){throw new AssertionError(answer);}
                public void onError(String message){expect(changeAccount&&message.contains("配置已变化"),message);}
            };
            Future<?> work=t.runtime.sendCancellable(SEARCH,listener);
            expect(retry.await(5,TimeUnit.SECONDS),"retry never entered");
            if(changeAccount)work.get(5,TimeUnit.SECONDS);
            else{
                expect(work.cancel(true),"cancel failed");
                // The next task on the same serial worker is a barrier. It reads only
                // the checkpoint, never sends a request or reuses the prior turn.
                t.turn("查看任务进度");
                expect("interrupted".equals(saved().optString("phase")),"cancel not checkpointed");
            }
            checkPosts(1);t.deep(false);
        }
        System.out.println("PASS 160 cancellation and provider change prevent retry before second POST");
    }
    void summary()throws Exception{
        t.deep(false);reset();
        json(envelope(message(search()),"tool_calls"));json(envelope(text(CUT),"length"));
        t.turn(SEARCH);checkPosts(2);
        expect("completed".equals(t.status)&&t.tools.equals(List.of(AgentTask.LOOKUP))&&t.answer.contains("1. **X**"),
                "summary failure lost native result: "+t.answer);
        reset();t.turn("把前两首保存到收藏");
        expect(bodies.isEmpty()&&t.env.favoriteWrites==1&&t.env.favorites.equals(t.env.discoveries.subList(0,2))
                &&"completed".equals(t.status),"lost follow-up refs: "+t.answer);
        System.out.println("PASS 160 truncated optional summary preserves native rows and order for a separately authorized follow-up");
    }
    public static void main(String[] argv)throws Exception{
        fakeHttps();AgentTruncation160 check=new AgentTruncation160();
        try{check.plain();check.reads();check.boundaries();check.cancelled();check.summary();}
        finally{check.t.runtime.shutdown();}
    }
}
