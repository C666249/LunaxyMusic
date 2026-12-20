package com.xingyu.music.agent;

import android.content.Context;
import org.json.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import static java.nio.charset.StandardCharsets.UTF_8;

/** No API key or service. Only the HTTPS endpoint and Android player/storage are simulated. */
final class AgentNativeWire157 implements AgentRuntime.Listener {
    record Response(int status,String mime,byte[] bytes) {}
    static final Deque<Response> script=new ArrayDeque<>();
    static final List<JSONObject> bodies=new ArrayList<>();
    static final List<String> destinations=new ArrayList<>();
    static void expect(boolean b,String why){if(!b)throw new AssertionError(why);}
    static void json(JSONObject data){script.add(new Response(200,"application/json",data.toString().getBytes(UTF_8)));}
    static void sse(String data){script.add(new Response(200,"text/event-stream; charset=UTF-8",data.getBytes(UTF_8)));}
    static void http(int code){script.add(new Response(code,"application/json",new byte[0]));}
    static void fakeHttps(){
        URL.setURLStreamHandlerFactory(scheme->!"https".equals(scheme)?null:new URLStreamHandler(){
            protected URLConnection openConnection(URL url){
                return new HttpURLConnection(url){
                    final ByteArrayOutputStream out=new ByteArrayOutputStream();
                    Response response;
                    public void connect(){}
                    public void disconnect(){}
                    public boolean usingProxy(){return false;}
                    public OutputStream getOutputStream(){return out;}
                    public int getResponseCode()throws IOException{
                        expect(!getInstanceFollowRedirects(),"credentials on redirect");
                        expect("Bearer mock-key".equals(getRequestProperty("Authorization")),"auth");
                        bodies.add(new JSONObject(out.toString(UTF_8)));
                        destinations.add(url.toString());
                        if(script.isEmpty())throw new AssertionError("unexpected POST #"+bodies.size());
                        response=script.removeFirst();
                        if(response.status==-1)throw new SocketTimeoutException();
                        if(response.status==-2){
                            JSONArray history=bodies.get(bodies.size()-1).getJSONArray("messages");
                            String receipt=new JSONObject(history.getJSONObject(history.length()-1).getString("content")).getString("receipt");
                            response=new Response(200,"application/json",envelope(text(receipt),"stop").toString().getBytes(UTF_8));
                        }
                        return response.status;
                    }
                    public String getContentType(){return response.mime;}
                    public InputStream getInputStream(){
                        return new ByteArrayInputStream(response.bytes){
                            // Split UTF-8 and SSE at arbitrary boundaries.
                            public int read(byte[] b,int off,int len){return super.read(b,off,Math.min(3,len));}
                        };
                    }
                };
            }
        });
    }
    final Context context=new Context();
    final AgentConfigStore config=new AgentConfigStore();
    final FakeMusicEnv env=new FakeMusicEnv();
    final AgentRuntime runtime=new AgentRuntime(context,config,new AgentToolRegistry(context,env));
    String status,answer;
    final List<String> tools=new ArrayList<>();
    public void onTaskOutcome(String s){status=s;}
    public void onToolStart(String name,String args){tools.add(name);}
    public void onToolResult(String name,boolean ok,String result){}
    public void onStatus(String s){}
    public void onAssistant(String s){answer=s;}
    public void onError(String s){answer=s;}
    static JSONObject fn(String id,String name,String args){
        return new JSONObject().put("id",id).put("type","function")
            .put("function",new JSONObject().put("name",name).put("arguments",args));
    }
    static JSONObject message(JSONObject... calls){
        return new JSONObject().put("role","assistant").put("tool_calls",new JSONArray(List.of(calls)));
    }
    static JSONObject envelope(JSONObject msg,String finish){
        return new JSONObject().put("choices",new JSONArray().put(new JSONObject()
                .put("index",0).put("message",msg).put("finish_reason",finish)));
    }
    static JSONObject timer(String id){return fn(id,"set_sleep_timer","{\"minutes\":30}");}
    static void reset(){script.clear();bodies.clear();destinations.clear();}
    void turn(String text)throws Exception{
        status=answer=null;tools.clear();
        runtime.sendCancellable(text,this).get(10,TimeUnit.SECONDS);
    }
    void missingFinish()throws Exception{
        reset();
        json(envelope(message(timer("timer-A")),null));
        http(400);
        turn(TIMER_GOAL);
        expect(env.timer==0&&tools.isEmpty()&&!"completed".equals(status),
            "missing finish_reason reached actual tool: "+tools+" "+status+" timer="+env.timer);
        System.out.println("PASS 157 missing finish_reason blocks native dispatch");
    }
    // Use a paraphrase outside the deterministic timer grammar to exercise the provider boundary.
    static final String TIMER_GOAL="请帮我定在30分钟后暂停";
    static final String DONE="data: [DONE]\n\n";
    static JSONObject text(String s){return new JSONObject().put("role","assistant").put("content",s);}
    static String event(JSONObject delta,String finish) {
        return "data: "+new JSONObject().put("choices",new JSONArray().put(new JSONObject().put("index",0)
                .put("delta",delta).put("finish_reason",finish)))+"\r\n\r\n";
    }
    void deep(boolean deep){
        config.selected=deep?new AgentConfigStore.Provider(true,"https://api.deepseek.com","deepseek-flash","mock-key")
                :new AgentConfigStore.Provider(false,"https://apihub.agnes-ai.com/v1","agnes-3.0-flash","mock-key");
    }
    void inert(String which)throws Exception{
        env.timer=0;
        turn(TIMER_GOAL);
        expect(env.timer==0 && tools.isEmpty() && !"completed".equals(status)
                && bodies.size()==1 && !String.valueOf(answer).contains("do-not-leak"),which+" "+tools+" "+answer);
    }
    void terminalRules()throws Exception{
        deep(true);
        JSONObject valid=timer("id");
        String end=event(message(timer("A").put("index",0)),"tool_calls");
        for(String data:List.of(end,end+DONE+end,event(message(timer("A").put("index",0)),null)+DONE,
                event(message(timer("A")),"tool_calls")+DONE,event(message(timer("A").put("index",1)),"tool_calls")+DONE,
                event(message(timer("A").put("index",0)),"stop")+DONE,event(message(timer("A").put("index",0)),null)
                        +event(message(timer("B").put("index",0)),"tool_calls")+DONE,
                end+"data: {\"error\":\"do-not-leak\"}\n\n"+DONE)){
            reset();sse(data);inert("SSE protocol");
        }
        JSONObject wrongArgs=timer("B");wrongArgs.getJSONObject("function").put("arguments",new JSONObject().put("minutes",30));
        JSONObject noType=timer("A");noType.remove("type");
        JSONArray twoChoices=new JSONArray().put(envelope(message(valid),"tool_calls").getJSONArray("choices").get(0))
                .put(new JSONObject().put("message",text("do-not-leak")));
        for(JSONObject packet:List.of(envelope(message(valid),"length"),envelope(message(valid),"content_filter"),
                envelope(message(valid),"stop"),envelope(message(valid),null),envelope(message(valid).put("role","tool"),"tool_calls"),
                envelope(message(valid).put("function_call",valid),"tool_calls"),envelope(message(valid).put("refusal","do-not-leak"),"tool_calls"),
                envelope(message(valid).put("reasoning_content",true),"tool_calls"),envelope(message(valid).put("content",1),"tool_calls"),
                envelope(message(valid),"tool_calls").put("error","do-not-leak"),
                new JSONObject().put("choices",twoChoices),envelope(message(valid,valid),"tool_calls"),
                envelope(message(valid,noType),"tool_calls"),envelope(message(valid,wrongArgs),"tool_calls"),
                envelope(message(valid,timer("A").put("id",100)),"tool_calls"),
                envelope(message(valid,timer("A").put("type","computer")),"tool_calls"),
                envelope(message(valid,fn("B","set_sleep_timer","{\"minutes\":30")),"tool_calls"),
                envelope(message(valid,fn("B","set_sleep_timer","{'minutes':30}")),"tool_calls"),
                envelope(message(valid,fn("B","set_sleep_timer","{\"minutes\":3,\"min\\u0075tes\":30}")),"tool_calls"),
                envelope(message(valid,fn("B","set_sleep_timer","{} {}")),"tool_calls"),
                envelope(text("<tool_call>do-not-leak</tool_call>"),"stop"),
                envelope(text("{\"tool_calls\":[{\"id\":\"do-not-leak\"}]}"),"stop"))){
            reset();json(packet);inert("JSON protocol");
        }
        reset();script.add(new Response(200,"application/json",new byte[]{(byte)0xc3,0x28}));inert("invalid UTF-8");
        reset();script.add(new Response(200,"application/json",("[".repeat(128)+"]".repeat(128)).getBytes(UTF_8)));inert("nesting");
        reset();script.add(new Response(200,"application/json",new byte[2*1024*1024+1]));inert("size");
        System.out.println("PASS 157 reject missing/contradictory terminals, trailing SSE, legacy/text calls, duplicate/conflicting IDs and malformed tail before any dispatch");
    }
    void transcript()throws Exception{
        deep(true);reset();
        String id0="call:Q-00",id1="call:Q-01";
        String first=event(message(fn(id1,"play_","{\"qu").put("index",1)).put("reasoning_content","private-"),null);
        String second=event(message(fn(id0,"get_play_","{").put("index",0)).put("reasoning_content","fragment"),null);
        String last=event(message(new JSONObject().put("index",0).put("function",new JSONObject().put("name","queue").put("arguments","}")),
                new JSONObject().put("index",1).put("function",new JSONObject().put("name","music")
                        .put("arguments","ery\":\"新歌🎶\"}"))),"tool_calls");
        sse(":keep-alive\r\n\r\n"+first+second+last+"data: {\"choices\":[],\"usage\":{\"total_tokens\":7}}\n\n"+DONE);
        json(envelope(text("查看队列已返回"),"stop"));
        turn("当前的播放列表有什么");
        expect("completed".equals(status) && env.playbackChanges==0 && tools.equals(List.of("get_play_queue","play_music")),
                "parallel response: "+answer+" "+status+" "+tools);
        expect(bodies.size()==2 && bodies.get(0).getBoolean("stream")
                && bodies.get(0).getJSONObject("thinking").getString("type").equals("disabled")
                && !bodies.get(0).getJSONArray("tools").toString().contains("play_music")
                && !bodies.get(1).has("tools"),"request shape");
        JSONArray rows=bodies.get(1).getJSONArray("messages");
        JSONObject assistant=rows.getJSONObject(rows.length()-3),q=rows.getJSONObject(rows.length()-2),p=rows.getJSONObject(rows.length()-1);
        expect("private-fragment".equals(assistant.getString("reasoning_content")) && assistant.getJSONArray("tool_calls").toString().contains("新歌🎶")
                && "tool".equals(q.getString("role")) && id0.equals(q.getString("tool_call_id"))
                && new JSONObject(q.getString("content")).getBoolean("verified") && id1.equals(p.getString("tool_call_id"))
                && "tool_not_offered".equals(new JSONObject(p.getString("content")).getString("code")),"round-trip receipt");
        expect(!answer.contains("private-")&&!new AgentLocalState(context).object("task").toString().contains("private-"),"persisted reason");
        reset();json(envelope(text("你好"),"stop"));turn("你好");
        expect(!bodies.toString().contains("private-") && !bodies.toString().contains(id0),"cross-turn protocol leakage");
        System.out.println("PASS 157 DeepSeek split/indexed SSE + Unicode, original receipt IDs, ephemeral reasoning, same-batch hidden tool rejection, no playback");
    }
    void profiles()throws Exception{
        deep(false);reset();
        JSONObject ag=timer("A");ag.remove("type");
        json(envelope(message(ag),"tool_calls"));turn(TIMER_GOAL);
        expect("completed".equals(status) && env.timer==1_800_000 && bodies.size()==1 && !bodies.get(0).getBoolean("stream")
                && !bodies.get(0).has("thinking") && "auto".equals(bodies.get(0).optString("tool_choice")),"Agnes JSON");
        reset();env.timer=0;json(envelope(message(ag),null));
        sse(event(message(ag),null)+"data: {\"choices\":[{\"index\":0,\"finish_reason\":\"tool_calls\"}]}\n\n");
        turn(TIMER_GOAL);
        expect(env.timer==1_800_000 && tools.size()==1 && bodies.size()==2 && !bodies.get(0).getBoolean("stream")
                && bodies.get(1).getBoolean("stream") && destinations.get(0).equals(destinations.get(1))
                && bodies.get(1).getJSONArray("tools").similar(bodies.get(0).getJSONArray("tools")),"Agnes fallback: "+answer);
        deep(true);reset();env.timer=0;http(415);json(envelope(message(timer("B")),"tool_calls"));turn(TIMER_GOAL);
        expect(env.timer==1_800_000 && tools.size()==1 && bodies.get(0).getBoolean("stream") && !bodies.get(1).getBoolean("stream")
                && destinations.get(1).equals(destinations.get(0)),"DeepSeek same-route fallback");
        config.selected=new AgentConfigStore.Provider(false,"https://custom.invalid/v1","agnostic","mock-key");
        reset();sse(event(message(timer("A").put("index",0)),"tool_calls"));inert("custom EOF");
        reset();json(envelope(message(ag),"tool_calls"));inert("custom missing type");
        System.out.println("PASS 157 official Agnes JSON, same-route SSE alternate with semantic EOF; DeepSeek 415 alternate; no relaxed parsing for custom endpoint");
    }
    void correction()throws Exception{
        deep(false);reset();env.timer=0;
        json(envelope(message(fn("bad-args","set_sleep_timer","{\"minutes\":\"30\"}")),"tool_calls"));
        json(envelope(message(timer("corrected")),"tool_calls"));
        turn(TIMER_GOAL);
        expect(env.timer==1_800_000&&"completed".equals(status)&&bodies.size()==2,"no tool correction: "+answer);
        JSONArray history=bodies.get(1).getJSONArray("messages");
        JSONObject receipt=history.getJSONObject(history.length()-1),error=new JSONObject(receipt.getString("content"));
        expect("bad-args".equals(receipt.getString("tool_call_id"))&&"invalid_parameter".equals(error.optString("code"))
                && "not_executed".equals(error.optString("status"))&&error.has("schema"),"missing correction feedback");
        for(int code:new int[]{401,403,402,429,302}){reset();http(code);inert("HTTP "+code);}
        reset();http(503);json(envelope(message(timer("ok")),"tool_calls"));turn(TIMER_GOAL);
        expect("completed".equals(status)&&bodies.size()==2&&tools.size()==1,"503 no retry");
        for(int code:new int[]{415,-1}){
            reset();env.timer=0;http(code);http(-1);turn(TIMER_GOAL);
            expect(bodies.size()==2&&tools.isEmpty()&&env.timer==0,"nested timeout retries");
        }
        String promise="已经帮你加好了。";
        for(boolean withSwitch:List.of(false,true)){
            reset();if(withSwitch)http(415);else json(envelope(text(promise),"stop"));
            json(envelope(text(promise),"stop"));turn("帮我把一首歌加入播放队列");
            expect(bodies.size()==2&&tools.isEmpty()&&!"completed".equals(status)&&!answer.contains(promise),"empty claim billing");
        }
        System.out.println("PASS 157 typed schema repair under original ID, no auth/rate/redirect retries; one 503 retry, no stacked fallback and two physical POST cap for empty claims");
    }
    void probe()throws Exception{
        Set<String> values=new HashSet<>();
        for(boolean deep:List.of(false,true)){
            deep(deep);reset();
            json(envelope(message(fn("probe-id","probe_receipt","{}")).put("reasoning_content","ephemeral"),"tool_calls"));
            http(-2);
            new AgentModelClient().probe(config.snapshot(),2500);
            expect(bodies.size()==2&&!bodies.get(0).toString().contains("get_play_queue")
                    && bodies.get(0).getJSONArray("tools").length()==1,"probe exposed business tools");
            JSONArray history=bodies.get(1).getJSONArray("messages");
            JSONObject result=history.getJSONObject(history.length()-1);
            String receipt=new JSONObject(result.getString("content")).getString("receipt");
            expect(receipt.matches("[a-f0-9]{24}")&&values.add(receipt)&&"probe-id".equals(result.getString("tool_call_id"))
                    && !bodies.get(0).toString().contains(receipt) && history.getJSONObject(history.length()-2).has("reasoning_content")==deep,"probe transcript");
        }
        for(boolean fakeFirst:List.of(false,true)){
            reset();
            json(envelope(message(fakeFirst?timer("wrong"):fn("probe-id","probe_receipt","{}")),"tool_calls"));
            json(envelope(text("连接成功"),"stop"));
            try{new AgentModelClient().probe(config.snapshot(),2500);throw new AssertionError("fake ping");}
            catch(IllegalStateException expected){expect(bodies.size()==(fakeFirst?1:2),"incorrect canary budget");}
        }
        System.out.println("PASS 157 two independent nonce canaries, no business tools; wrong tool or generic success rejected");
    }
    public static void main(String[] args)throws Exception{
        fakeHttps();
        AgentNativeWire157 t=new AgentNativeWire157();
        try{t.missingFinish();t.terminalRules();t.transcript();t.profiles();t.correction();t.probe();}
        finally{t.runtime.shutdown();}
    }
}
