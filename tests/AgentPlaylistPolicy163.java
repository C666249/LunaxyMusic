package com.xingyu.music.agent;

import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;
import static com.xingyu.music.agent.AgentNativeWire157.*;
import static com.xingyu.music.agent.AgentPlaylistPlan163.*;
import static com.xingyu.music.agent.PlaylistCreation158.*;

/** Adversarial policy, actual runtime/store, scripted model and Android ports. */
final class AgentPlaylistPolicy163 {
    static final Intent PHONE=CASES.get(0), UNSEEN=CASES.get(1);
    static void zero(PlaylistCreation158 t,String cause){
        t.check(!"completed".equals(t.status)&&t.env.creates==0&&t.env.timerWrites==0&&t.env.playlistWrites==0
                &&t.env.playbackChanges==0&&t.env.writes==0&&t.env.favoriteWrites==0,cause);
    }
    static void stopped(PlaylistCreation158 t,int requests,String cause){
        zero(t,cause);
        t.check(t.form==null&&bodies.size()==requests&&t.tools.stream().allMatch(TOOL::equals)&&t.env.recommendations==0,cause);
        for(int i=0;i<requests;i++)isolated(bodies.get(i),PHONE,i>0);
    }
    static void guard(PlaylistCreation158 t)throws Exception{
        t.seed("private-playlist-id","A");
        t.runtime.restoreConversation(new JSONArray().put(new JSONObject().put("role","assistant").put("content","上一轮隐私")));
        for(String replacement:List.of("从播放队列里","从上次结果中","从我的收藏里","从另一个歌单中","先播放再","不要","先删除再")){
            reset();t.turn(PHONE.text().replace("从中",replacement));stopped(t,0,"mismatched scope "+replacement);
        }
        for(String gap:List.of("不要加到","如果加到","加到《另一个》或","新建歌单再加到","取消定时再加到")){
            reset();t.turn(PHONE.text().replace("加到",gap));stopped(t,0,"unsupported action "+gap);
        }
        for(String duration:List.of("20 分钟或 30 分钟","0 分钟","999 分钟","1.5 小时")){
            reset();t.turn(PHONE.text().replace("30 分钟",duration));stopped(t,0,"ambiguous or invalid time");
        }
        for(String slot:List.of("song_refs","playlist_id","playlist","style","create","play","approved","tool","pool","pick")){
            reset();reply("p",PHONE.args().put(slot,"forged"));t.turn(PHONE.text());stopped(t,1,"extra proposal slot "+slot);
        }
        reset();reply("bad",PHONE.args().put("minutes","30"));t.turn(PHONE.text());stopped(t,1,"coercion");
        reset();json(envelope(message(fn("m",TOOL,PHONE.args().toString()),timer("side")),"tool_calls"));
        t.turn(PHONE.text());stopped(t,1,"mixed actions");
        reset();json(envelope(message(timer("direct")),"tool_calls"));t.turn(PHONE.text());stopped(t,1,"direct write");
        reset();json(envelope(text("已经放好并开始计时"),"stop"));t.turn(PHONE.text());stopped(t,1,"prose success");
        reset();json(envelope(message(fn("cut",TOOL,PHONE.args().toString())),"length"));
        t.turn(PHONE.text());stopped(t,1,"truncated function");
        for(int status:List.of(429,503,-1)){
            reset();http(status);t.turn(PHONE.text());stopped(t,1,"outage "+status);
            t.check("failed".equals(t.status),"outage is not pending confirmation");
            if(status>0)t.check(t.answer.contains("HTTP "+status),"missing safe HTTP status");
        }
        for(JSONObject bad:List.of(PHONE.args().put("selection","我选9首"),
                PHONE.args().put("selection","你推荐3首，我任选"),PHONE.args().put("minutes",31))){
            reset();reply("first",bad);reply("again",bad);
            t.turn(PHONE.text());stopped(t,2,"unbounded corrections");
        }
        reset();reply("bad",PHONE.args().put("minutes",1));reply("bad",PHONE.args());
        t.turn(PHONE.text());stopped(t,2,"reused call ID");
        System.out.println("PASS no out-of-scope plans, invented IDs/counts/durations, mixed writes, truncation, outages or fake successes");
    }

    static void correction(PlaylistCreation158 t)throws Exception{
        t.seed("private-playlist-id","A");
        // Captured failure shape on Agnes: one intent, twelve calls, length stop.
        JSONObject[] burst=new JSONObject[12];
        for(int i=0;i<burst.length;i++)burst[i]=fn("bad_"+i,TOOL,PHONE.args().put("minutes",99).toString());
        reset();json(envelope(message(burst),"length"));reply("fresh",PHONE.args());
        t.turn(PHONE.text());zero(t,"proposal retry wrote before approval");
        t.check(t.form!=null&&bodies.size()==2&&t.tools.equals(List.of(TOOL,REC))
                &&!bodies.get(1).getBoolean("stream")&&!bodies.get(1).toString().contains("bad_")
                &&!bodies.get(1).getBoolean("parallel_tool_calls")
                &&!bodies.get(1).getJSONArray("messages").similar(bodies.get(0).getJSONArray("messages")),"expected fresh JSON after burst");
        t.choose((int[])null);
        reset();json(envelope(message(burst),"length"));json(envelope(message(burst),"length"));
        t.turn(PHONE.text());zero(t,"repeated burst");t.check(t.form==null&&bodies.size()==2&&t.tools.isEmpty(),"bounded burst recovery");
        for(JSONObject request:bodies)isolated(request,PHONE,false);
        reset();reply("first",PHONE.args().put("minutes",99));reply("second",PHONE.args());
        t.turn(PHONE.text());
        zero(t,"a corrective proposal is not an approval");
        isolated(bodies.get(1),PHONE,true);
        String instruction=bodies.get(0).getJSONArray("messages").getJSONObject(0).getString("content");
        t.check(instruction.contains("我选3首")&&instruction.contains("30")&&!instruction.contains("private-playlist-id"),
                "grounded options advertised, no store identity");
        JSONArray ms=bodies.get(1).getJSONArray("messages");
        t.check(t.form!=null&&t.form.expectedCount==3&&ms.getJSONObject(2).getJSONArray("tool_calls")
                .getJSONObject(0).getString("id").equals("first")&&"first".equals(ms.getJSONObject(3).getString("tool_call_id"))
                &&"tool".equals(ms.getJSONObject(3).getString("role"))&&t.tools.equals(List.of(TOOL,TOOL,REC))
                &&!t.receipts.get(0).getBoolean("accepted")&&t.receipts.get(1).getBoolean("accepted"),"unpaired correction");
        t.choose((int[])null);zero(t,"cancel");t.check("cancelled".equals(t.status),"not cancelled");
        reset();reply("pick",UNSEEN.args());t.turn(UNSEEN.text());t.env.store().removePlaylist("private-playlist-id");
        t.seed("replacement","B");t.choose(0,1);
        zero(t,"a replacement may not inherit a previous tap");
        t.check(t.form!=null&&!t.form.multiple,"fresh disambiguation required");
        t.choose((int[])null);
        t.env.store().removePlaylist("replacement");
        reset();reply("pick",UNSEEN.args());t.turn(UNSEEN.text());zero(t,"missing playlist was created");
        t.check(t.form==null,"missing target prompted as present");
        System.out.println("PASS bounded paired correction, cancel, no retargeting or creation after replacement/disappearance");
    }
    static void scope(PlaylistCreation158 t)throws Exception{
        String unknown="我想从你推荐的一组爵士那里挑两首，归入已有歌单，半小时后暂停";
        JSONObject valid=new JSONObject().put("selection","我选2首").put("minutes",30);
        // Existing before the planner: the generic recovery turn advertised
        // the sleep timer despite a not-yet-bound playlist and no approved IDs.
        t.seed("mine","A");
        reset();json(envelope(message(timer("wrong")),"tool_calls"));
        t.turn(unknown);
        zero(t,"early timer from unbound playlist");
        t.check(bodies.size()==1&&bodies.get(0).getJSONArray("tools").length()==1
                &&bodies.get(0).getJSONArray("tools").getJSONObject(0).getJSONObject("function").getString("name").equals(TOOL)
                &&t.form==null&&t.tools.isEmpty(),"unbound transfer escaped the proposal lane");
        for(String bad:List.of(unknown.replace("爵士","未知曲风"),unknown.replace("爵士","爵士和摇滚"),
                "推荐两首爵士，我来挑三首加入歌单《夜晚 R&B》",
                "我挑三首加入歌单《夜晚 R&B》，你先推荐两首爵士",
                "推荐两首备选爵士，我自己圈三首放进《夜晚 R&B》歌单",
                "让你选三首R&B放进《夜晚 R&B》歌单",
                "我从爵士选两首放进歌单《夜晚 R&B》，30分钟后暂停，再帮我点赞")){
            reset();t.turn(bad);stopped(t,0,"unsupported or inverted role "+bad);
        }
        for(String verb:List.of("圈","勾","选定","挑出")){
            String request="摇滚来一批吧；我要从里面"+verb+"三首，塞进歌单「夜晚 R&B」。过二十分钟暂停。";
            reset();reply("plan",new JSONObject().put("selection","我选3首").put("minutes",20));t.turn(request);
            JSONArray options=bodies.get(0).getJSONArray("tools").getJSONObject(0).getJSONObject("function")
                    .getJSONObject("parameters").getJSONObject("properties").getJSONObject("selection").getJSONArray("enum");
            t.check(options.length()==1&&"我选3首".equals(options.getString(0))
                    &&t.form!=null&&t.form.expectedCount==3&&t.form.labels.size()==5,"pick quota became pool "+verb);
            t.choose((int[])null);zero(t,"misread pick changed state");
        }
        String read="歌单《夜晚 R&B》有没有好听的爵士，介绍几首里面收录的歌曲";
        t.check(AgentPlaylistPlanner.inspect(new AgentTask(read))==null,"read-only playlist lookup hijacked");
        for(boolean cancel:List.of(true,false)){
            reset();reply("pick",valid);t.turn(unknown);
            t.check(t.form!=null&&t.form.multiple&&t.form.expectedCount==2&&t.form.title.contains("30 分钟"),"no source picker");
            t.choose(1,0);
            zero(t,"single local list was implicitly approved");
            t.check(t.form!=null&&!t.form.multiple&&t.form.labels.size()==1&&t.form.labels.get(0).contains(NAME),
                    "need live target choice even with exactly one list");
            if(cancel){t.choose((int[])null);zero(t,"cancelled target followed by timer");}
            else {
                t.choose(0);
                t.check("completed".equals(t.status)&&t.env.playlistWrites==1&&t.env.timerWrites==1&&t.env.timer==1800000L
                        &&keys(t.fetch("mine")).equals(List.of("Y","X","A"))&&bodies.size()==1
                        &&t.tools.equals(List.of(TOOL,REC,GET,ADD,GET,TIMER)),"target identity and remaining goal");
            }
        }
        System.out.println("PASS unnamed transfer asks for a live target; never swaps impossible quotas, proposes read-only transfer or exposes early timer");
    }
    static void recovery(PlaylistCreation158 t)throws Exception{
        t.seed("private-playlist-id","A");t.env.timerDisconnected=true;
        reset();reply("first",UNSEEN.args());t.turn(UNSEEN.text());t.choose(1,0);
        JSONObject prior=new AgentLocalState(t.context).pending();
        t.check("partial".equals(t.status)&&t.env.playlistWrites==1&&t.env.timerWrites==0
                &&"validated".equals(prior.getJSONObject("planner").getString("state"))
                &&prior.getJSONObject(AgentPlaylistPlanner.CHECKPOINT).similar(UNSEEN.args()),"missing validated checkpoint");
        t.env.timerDisconnected=false;
        t.config.selected=new AgentConfigStore.Provider(false,"https://apihub.agnes-ai.com/v1","agnes-3.0-flash","");
        t.resumeFresh();
        t.check(t.tools.equals(List.of(GET,TIMER))&&t.env.playlistWrites==1&&t.env.timerWrites==1&&t.env.timer==1800000L
                &&bodies.size()==1&&"completed".equals(t.status),"repeated model or replayed playlist");
        prior.getJSONObject(AgentPlaylistPlanner.CHECKPOINT).put("minutes",90);
        boolean rejected=false;
        try{AgentPlaylistPlanner.restore(new AgentTask(UNSEEN.text()),prior);}catch(IllegalStateException expected){rejected=true;}
        t.check(rejected,"tampered plan restored");
        System.out.println("PASS new runtime verifies only missing step without new model request or playlist mutation");
    }
    interface Run{void exercise(PlaylistCreation158 t)throws Exception;}
    public static void main(String[] ignored)throws Exception{
        fakeHttps();
        for(Run run:List.<Run>of(AgentPlaylistPolicy163::guard,AgentPlaylistPolicy163::correction,AgentPlaylistPolicy163::scope,AgentPlaylistPolicy163::recovery)){
            reset();var t=new PlaylistCreation158();
            try{run.exercise(t);}finally{t.runtime.shutdown();}
        }
    }
}
