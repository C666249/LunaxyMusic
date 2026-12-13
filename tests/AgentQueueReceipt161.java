package com.xingyu.music.agent;

import com.xingyu.music.model.Song;
import java.util.*;
import org.json.*;
import static com.xingyu.music.agent.AgentNativeWire157.*;

/** Public runtime, wire, journal, readback and actual queue codec. Only Android,
 * HTTPS and device storage are simulated. Position oracle uses the final list. */
final class AgentQueueReceipt161 {
    static final String GOAL="把周杰伦的《晴天》放到当前歌曲之后的第 3 个待播位置。别切歌，操作后告诉我它实际排第几。";
    static final String QUESTION="不是后三个吗，怎么变成下一首了";
    static final Song REQUESTED=new Song("wy","sunny","晴天","周杰伦","叶惠美","",180000L);
    static final Song COVER=new Song("wy","cover","晴天","其他歌手","","",180000L);
    static AgentNativeWire157 scenario(){
        AgentNativeWire157 t=new AgentNativeWire157(); reset();
        t.env.queue.clear();
        for(int i=1;i<=22;i++)t.env.queue.add(FakeMusicEnv.song("track"+i));
        t.env.playing=t.env.queue.get(17);
        t.env.discoveries.clear();t.env.discoveries.add(REQUESTED);
        return t;
    }
    static void wrongDefault(String position){
        json(envelope(text("{}"),"stop")); // V160 planner (3 goals)
        json(envelope(message(fn("1","get_play_queue","{}"),fn("2","search_music_catalog","{\"query\":\"周杰伦 晴天\"}"),
                fn("3","get_now_playing","{}")),"tool_calls"));
        json(envelope(message(fn("4","add_to_queue","{\"song_refs\":[\"song_23\"]"+position+"}")),"tool_calls"));
    }
    static void replay(String goal,String position)throws Exception{
        AgentNativeWire157 t=scenario();
        try{
            wrongDefault(position);
            t.turn(goal);int at=t.env.queue.indexOf(REQUESTED), cursor=t.env.queue.indexOf(t.env.playing);
            System.out.println("queue replay posts="+bodies.size()+" tools="+t.tools+" actual="+(at+1)+" upcoming="+(at-cursor)+" "+t.status+" "+t.answer);
            expect("completed".equals(t.status)&&at==20&&cursor==17&&t.env.writes==1&&t.env.playbackChanges==0
                    &&t.answer.contains("队列第 21 首")&&t.answer.contains("距当前曲目 3 首"),"wrong queue position");
        }finally{t.runtime.shutdown();}
    }
    static void followupAndIdentity()throws Exception{
        AgentNativeWire157 t=scenario();
        try{
            t.config.selected=new AgentConfigStore.Provider(false,"https://example.invalid/v1","stub","");
            expect(AgentRuntime.nativeQueueChoice(GOAL)&&AgentRuntime.nativeQueueChoice(QUESTION),"composer requires model key");
            t.env.queue.set(18,COVER);
            t.env.discoveries.add(0,COVER);
            t.turn(GOAL);
            expect(t.env.queue.get(20)==REQUESTED&&t.env.queue.get(18)==COVER&&t.env.searchCalls==1
                    &&"completed".equals(t.status)&&t.env.writes==1,"substituted wrong artist or location");
            t.turn(QUESTION);
            expect("completed".equals(t.status)&&t.tools.equals(List.of("get_play_queue"))
                    &&t.answer.contains("待播第 3 首")&&t.answer.contains("晴天")&&t.answer.contains("只核对"),"follow-up: "+t.answer);
            Collections.swap(t.env.queue,20,18); // human edit after successful placement
            t.turn(QUESTION);
            expect(t.tools.equals(List.of("get_play_queue"))&&t.answer.contains("待播第 1 首")&&t.answer.contains("与上次回执不同")
                    &&t.env.queue.get(18)==REQUESTED&&t.env.writes==1&&t.env.playbackChanges==0,"stale position replayed: "+t.answer);
            t.env.queue.set(18,new Song("wy","different-recording","晴天","周杰伦","叶惠美","",180000L));
            t.turn(QUESTION);
            expect(!"completed".equals(t.status)&&t.answer.contains("原录音")&&t.env.writes==1,"canonical alias mistaken for original: "+t.answer);
            t.runtime.restoreConversation(new JSONArray().put(text("歌曲在待播第 3 首")));
            t.turn(QUESTION);
            expect(t.tools.isEmpty()&&!"completed".equals(t.status)&&!t.answer.contains("晴天")
                    &&t.env.writes==1&&t.env.playbackChanges==0&&bodies.isEmpty(),"cross-session or speech reused: "+t.answer);
        }finally{t.runtime.shutdown();}
        System.out.println("PASS 161 no-key composer, explicit artist, live read-only challenge, changed position, same-key replacement, session isolation");
    }
    static void placements()throws Exception{
        for(String where:List.of("当前歌曲之后的第 3 个待播位置","当前这首歌后面的第三首","这首曲目之后的第３个位置",
                "第三个待播位置","当前歌曲往后数第三个","接下来的第三首","待播第3首")){
            AgentNativeWire157 t=scenario();
            try{
                t.env.queue.set(18,REQUESTED);
                t.turn("把周杰伦的《晴天》移动到"+where+"，不要切歌。");
                expect(t.env.queue.get(20)==REQUESTED&&t.env.queue.size()==22&&t.env.searchCalls==0&&t.env.writes==1
                    &&t.env.playbackChanges==0&&"completed".equals(t.status),"failed move "+where+" "+t.answer);
                t.turn(GOAL);
                expect(t.env.queue.get(20)==REQUESTED&&t.env.writes==1&&"completed".equals(t.status),"repeat duplicated "+where);
            }finally{t.runtime.shutdown();}
        }
        AgentNativeWire157 t=scenario();
        try{
            t.env.discoveries.clear();t.env.discoveries.add(COVER);t.turn(GOAL);
            expect(!"completed".equals(t.status)&&t.env.writes==0,"other artist substituted");
            t.env.discoveries.add(REQUESTED);t.env.playing=t.env.queue.get(20);
            t.turn(GOAL);
            expect("waiting_confirmation".equals(t.status)&&t.env.writes==0&&t.answer.contains("放不下"),"short queue became next");
        }finally{t.runtime.shutdown();}
        System.out.println("PASS 161 seven ordinal variants, actual move, no duplicate on replay, missing artist and short queue stay inert");
    }
    static void changedAfterCommit()throws Exception{
        FakeMusicEnv env=new FakeMusicEnv(){
            public void agentRunMusicEdit(Runnable edit){edit.run();playing=queue.get(1);}
        };
        env.discoveries.clear();env.discoveries.add(REQUESTED);
        android.content.Context c=new android.content.Context();
        AgentRuntime rt=new AgentRuntime(c,new AgentConfigStore(),new AgentToolRegistry(c,env));
        AgentNativeWire157 listener=scenario();
        try{
            rt.sendCancellable(GOAL,listener).get(10,java.util.concurrent.TimeUnit.SECONDS);
            expect("unverified".equals(listener.status)&&env.writes==1&&!listener.answer.contains("：已核验")
                    &&!new AgentLocalState(c).object("task").getJSONObject("in_flight").isEmpty(),"green after playhead race: "+listener.answer);
        }finally{rt.shutdown();listener.runtime.shutdown();}
        System.out.println("PASS 161 playhead changed after journal commit → unverified, no repeat write");
    }
    static void modelMove()throws Exception{
        for(int source:List.of(5,19)){
            AgentNativeWire157 t=scenario();
            try{
                Song requested=t.env.queue.get(source-1), playing=t.env.playing;
                json(envelope(text("{}"),"stop"));
                json(envelope(message(fn("r","get_play_queue","{}"),fn("s","get_now_playing","{}")),"tool_calls"));
                // Provider's absolute 'to' is wrong, even the cursor itself can shift.
                json(envelope(message(fn("m","edit_play_queue",new JSONObject().put("action","move")
                        .put("from",source-1).put("to",18).toString())),"tool_calls"));
                t.turn("把播放队列第"+source+"首移动到当前歌曲之后的第3个待播位置");
                int gap=t.env.queue.indexOf(requested)-t.env.queue.indexOf(playing);
                expect(t.env.playing==playing&&gap==3&&t.env.writes==1&&t.env.playbackChanges==0
                        &&t.tools.equals(List.of("get_play_queue","get_now_playing","edit_play_queue"))&&"completed".equals(t.status),
                        "unbound model move: "+t.status+" "+t.tools+" "+gap+" "+t.answer);
                t.turn(QUESTION);
                expect(t.tools.equals(List.of("get_play_queue"))&&t.answer.contains("待播第 3 首")&&t.env.writes==1,
                        "failed to recheck prior edit: "+t.answer);
            }finally{t.runtime.shutdown();}
        }
        System.out.println("PASS 161 provider edit_play_queue: source on either side of cursor, stale destination corrected, live recheck");
    }
    public static void main(String[] args)throws Exception{
        fakeHttps();replay(GOAL,",\"position\":\"next\"");
        expect(bodies.isEmpty(),"simple request used provider");
        for(String arg:List.of("",",\"position\":\"next\"",",\"upcoming_number\":1",",\"upcoming_number\":3",",\"insert_index\":18")){
            replay("请处理一下："+GOAL,arg);
            expect(bodies.size()==3&&script.isEmpty(),"provider preflight not exercised");
        }
        followupAndIdentity();placements();changedAfterCommit();modelMove();
    }
}
