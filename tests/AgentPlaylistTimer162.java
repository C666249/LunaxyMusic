package com.xingyu.music.agent;

import com.xingyu.music.model.ImportedPlaylist;
import java.util.List;
import org.json.JSONObject;

import static com.xingyu.music.agent.AgentNativeWire157.*;
import static com.xingyu.music.agent.PlaylistCreation158.*;

/** Exercise the real composer runtime, selection, goal graph, LibraryStore, journal
 * and restart paths. Only Android ports, HTTPS and catalog rows are synthetic. */
final class AgentPlaylistTimer162 {
    // This is the exact message from the handset, including spaces, punctuation and scope.
    static final String PHONE="推荐几首适合夜晚听的 R&B，让我从中选 3 首。选完后加到已有的《夜晚 R&B》歌单，再设置 30 分钟后暂停。不要重复创建歌单，也别切歌。";
    static final String SHORT="选三首夜晚 R&B，加到歌单，再设 30 分钟后暂停";
    static final String NAMED="推荐几首适合夜晚听的 R&B，让我点选三首。选完后，把选中的歌加到「夜晚 R&B」歌单。"
            +"如果已有同名歌单，就用已有的，不要重复创建，也不要播放。再设 30 分钟后暂停。";
    static final String ADD=AgentPlaylistDraft.ADD, GET=AgentPlaylistDraft.GET, TIMER=AgentTask.TIMER, REC=AgentTask.REC;

    static void handset(PlaylistCreation158 t)throws Exception{
        t.config.selected=new AgentConfigStore.Provider(false,"https://apihub.agnes-ai.com/v1","agnes-3.0-flash",""); // offline path
        t.seed("mine","A");t.turn(PHONE);
        t.check(AgentRuntime.nativeQueueChoice(PHONE)&&t.form!=null&&t.form.expectedCount==3
                &&t.form.labels.size()==5&&t.form.title.contains("30 分钟")&&t.form.title.contains(NAME)
                &&t.tools.equals(List.of(REC))&&t.env.timerWrites==0&&t.env.playlistWrites==0,"handset picker before writes");
        t.choose(2,0,1);
        t.check("completed".equals(t.status)&&t.tools.equals(List.of(REC,GET,ADD,GET,TIMER))
                &&keys(t.fetch("mine")).equals(List.of("Z","X","Y","A"))&&t.env.playlistWrites==1
                &&t.env.timerWrites==1&&t.env.timer==1800000L,"handset goal not verified");
        System.out.println("PASS handset verbatim → picker before any writes, membership and 30 minute countdown verified");
    }
    static void candidateScope(PlaylistCreation158 t)throws Exception{
        t.config.selected=new AgentConfigStore.Provider(false,"https://apihub.agnes-ai.com/v1","agnes-3.0-flash",""); // offline path
        t.seed("mine","A");
        for(String request:List.of("让我选 3 首","我来自己从中挑三首","我从这些候选歌曲里选择 ３ 首歌",
                "让我在推荐结果里亲自挑选三首", "由我从里面点选三首","供我从你推荐的歌曲中选三首")){
            String text=PHONE.replace("让我从中选 3 首",request);
            t.turn(text);
            t.check(t.form!=null&&t.form.expectedCount==3&&t.tools.equals(List.of(REC))
                    &&"R&B".equals(t.env.style)&&t.form.title.contains(NAME),"unbound current-candidate referent "+request);
            t.choose((int[])null);
        }
        for(String scope:List.of("从播放队列里","从我收藏里","从上次的结果里","从另一个歌单里","不要","先播放再",
                "让你帮我","从中选两首再","从中别","从中删除后")){
            String text=PHONE.replace("从中",scope);
            AgentTask task=new AgentTask(text);
            t.check(task.draft==null&&!task.hasWrites()&&task.awaiting,"source or action drift "+scope+": "+task.required);
            // A provider proposal cannot resolve the missing source, mint native IDs or authorize writes.
            t.check(task.interpretation("{\"kind\":\"intent\",\"action\":\"queue_insert\",\"title\":\"夜晚 R&B\",\"upcoming\":3}")==null,
                    "proposal bypassed preflight");
            t.turn(text);
            t.check(t.form==null&&t.tools.isEmpty()&&!"completed".equals(t.status),"unsafe scope picker "+scope);
        }
        t.check(t.env.timerWrites==0&&t.env.playlistWrites==0,"scope tests committed side effects");
        System.out.println("PASS current result references, source substitution/negation rejection, no proposal authorization");
    }
    static void named(PlaylistCreation158 t)throws Exception {
        t.seed("mine","A","X");t.turn(NAMED);
        System.out.println("162 composer: "+t.status+" "+t.tools+" "+t.answer);
        t.check(AgentRuntime.nativeQueueChoice(NAMED)&&t.form!=null&&t.form.multiple&&t.form.expectedCount==3
                &&t.form.title.contains("30 分钟")&&t.env.playlistWrites==0&&t.env.timerWrites==0,"missing typed draft");
        t.choose(2,0);
        t.check(t.form!=null&&t.env.playlistWrites==0&&t.env.timerWrites==0,"wrong count changed state");
        t.choose(2,0,1);
        t.check("completed".equals(t.status)&&t.tools.equals(List.of(REC,GET,ADD,GET,TIMER))
                &&keys(t.fetch("mine")).equals(List.of("Z","Y","A","X"))&&t.env.playlistWrites==1
                &&t.env.timerWrites==1&&t.env.timer==1800000L&&t.answer.contains("30 分钟")
                &&t.plans.get(t.plans.size()-1).length()==5,"readback before timer, ordered missing subset");
        t.env.timer=0;t.turn(NAMED);t.choose(0,1,2);
        t.check("completed".equals(t.status)&&t.env.playlistWrites==1&&t.env.timerWrites==2
                &&t.tools.equals(List.of(REC,GET,GET,TIMER))&&t.answer.contains("已在歌单"),"already-satisfied membership stopped loop");
        System.out.println("PASS 162 exact candidate count, same ID, missing subset, all-present → timer");
    }
    static void targets(PlaylistCreation158 t)throws Exception{
        t.seed("mine","A");t.turn(SHORT);
        t.check(t.form!=null&&t.form.expectedCount==3&&"R&B".equals(t.env.style),"missing short form");
        t.choose(2,1,0);
        t.check(t.form!=null&&!t.form.multiple&&t.form.labels.size()==1&&t.form.labels.get(0).contains(NAME)
                &&t.env.playlistWrites==0&&t.env.timerWrites==0,"unnamed must ask even with one local list");
        t.choose((int[])null);
        t.check("cancelled".equals(t.status)&&t.env.playlistWrites==0&&t.env.timerWrites==0,"cancel performed work");
        t.seed("other","B","C");t.turn(NAMED);t.choose(1,2,3);
        t.check(t.form!=null&&!t.form.multiple&&t.form.labels.size()==2&&t.env.timerWrites==0,"same name requires choice");
        t.choose(t.form.labels.get(0).contains("1 首")?0:1);
        t.check("completed".equals(t.status)&&t.env.playlistWrites==1&&t.env.timerWrites==1
                &&keys(t.fetch("mine")).equals(List.of("Y","Z","W","A"))&&keys(t.fetch("other")).equals(List.of("B","C")),"wrong playlist");
        System.out.println("PASS 162 unnamed and same-name destinations, cancel before confirmation, no auto-create");
    }
    static void missingTimer(PlaylistCreation158 t)throws Exception{
        t.seed("mine","A");t.env.timerDisconnected=true;t.turn(NAMED);t.choose(1,2,0);
        t.check("partial".equals(t.status)&&t.env.playlistWrites==1&&t.env.timerWrites==0
                &&"not_executed".equals(t.receipts.get(4).optString("status"))&&t.answer.contains("继续上次任务"),
                "not connected timer was dispatched or declared complete");
        JSONObject pending=new AgentLocalState(t.context).pending();
        String id=pending.getString("id");
        t.env.timerDisconnected=false;t.turn("你记住了我哪些音乐偏好");
        t.check(t.env.timerWrites==0&&t.env.playlistWrites==1,"unrelated turn resumed timer");
        t.resumeFresh();
        t.check("completed".equals(t.status)&&t.env.playlistWrites==1&&t.env.timerWrites==1&&t.env.timer==1800000L
                &&t.tools.equals(List.of(GET,TIMER))&&t.env.recommendations==1
                &&new AgentLocalState(t.context).object("task").getString("id").equals(id),"restart replayed writes or lost pending task");
        t.resumeFresh();
        t.check(t.tools.isEmpty()&&t.env.timerWrites==1,"completed job replayed");
        System.out.println("PASS 162 disconnected → independent question → new runtime verifies original playlist and sets remaining timer only");
    }
    static void mismatch(PlaylistCreation158 t)throws Exception{
        t.seed("mine","A");t.env.badRead=true;t.turn(NAMED);t.choose(0,1,2);
        t.check(!"completed".equals(t.status)&&t.env.playlistWrites==1&&t.env.timerWrites==0,"timer ran despite failed predecessor");
        t.env.badRead=false;t.resumeFresh();
        t.check(!"completed".equals(t.status)&&t.env.playlistWrites==1&&t.env.timerWrites==0&&t.tools.equals(List.of(GET)),"changed order redirected continuation");
        System.out.println("PASS 162 failed playlist verification blocks timer and duplicate add");
    }
    static void unknown(PlaylistCreation158 t)throws Exception{
        t.seed("mine","A");t.env.hideTimer=true;t.turn(NAMED);t.choose(1,0,2);
        t.check("partial".equals(t.status)&&t.env.timerWrites==1&&t.env.timer==1800000L,"lost timer receipt reported success");
        t.env.hideTimer=false;t.env.timerDisconnected=true;t.resumeFresh();
        t.check(!"completed".equals(t.status)&&t.env.timerWrites==1,"disconnected pending minutes mistaken for timer");
        t.env.timerDisconnected=false;t.resumeFresh();
        t.check("completed".equals(t.status)&&t.env.timerWrites==1&&t.env.playlistWrites==1,"unknown timer blindly retried");
        System.out.println("PASS 162 unknown timer reconciled against connected playback without extending deadline");
    }
    static void changed(PlaylistCreation158 t)throws Exception{
        t.seed("mine","A");t.env.timerDisconnected=true;t.turn(NAMED);t.choose(1,2,0);
        t.env.timerDisconnected=false;t.env.timer=370000L;t.resumeFresh();
        t.check(!"completed".equals(t.status)&&t.env.timerWrites==0&&t.env.timer==370000L&&t.env.playlistWrites==1,
               "resume overwrote user's later timer");
        System.out.println("PASS 162 later manual timer not overwritten on resume");
    }
    static void lost(PlaylistCreation158 t)throws Exception{
        t.seed("mine","A");t.env.loseAck=true;t.turn(NAMED);t.choose(0,2,1);
        t.check("completed".equals(t.status)&&t.env.playlistWrites==1&&t.env.timerWrites==1
                &&t.receipts.get(3).optBoolean("reconciled"),"lost playlist ack stopped remaining work");
        System.out.println("PASS 162 acknowledged by actual playlist read, with one add and one timer");
    }
    static void ackLost(PlaylistCreation158 t)throws Exception{
        t.seed("mine","A");t.env.loseTimerAck=true;t.turn(SHORT);t.choose(2,0,1);t.choose(0);
        t.check("completed".equals(t.status)&&t.env.timerWrites==1&&t.env.playlistWrites==1
                &&t.tools.equals(List.of(REC,GET,ADD,GET,TIMER,TIMER))&&t.receipts.get(5).optBoolean("reconciled")
                &&t.answer.contains("睡眠定时：已核验")&&!t.answer.contains("未确认完成"),"lost timer ack");
        System.out.println("PASS 162 explicit unnamed destination and failed post-dispatch acknowledgement settled by one read");
    }
    static void finishingCrash(PlaylistCreation158 t)throws Exception{
        t.seed("mine","A");t.turn(NAMED);t.choose(0,2,1);
        t.check("completed".equals(t.status),"setup did not complete");
        // Last tool receipt has been committed; simulate loss of the subsequent done checkpoint.
        AgentLocalState local=new AgentLocalState(t.context);
        local.checkpoint(local.object("task").put("phase","running").put("resumable",true));
        t.env.timer=0;t.resumeFresh();
        t.check(!"completed".equals(t.status)&&t.env.timerWrites==1&&t.env.playlistWrites==1
                &&t.tools.equals(List.of(TIMER)),"stale timer receipt treated as an active timer after cancellation");
        t.env.timer=1800000L;t.resumeFresh();
        t.check("completed".equals(t.status)&&t.env.timerWrites==1&&t.env.playlistWrites==1
                &&t.tools.equals(List.of(TIMER,GET)),"failed to reconcile both results after crash");
        System.out.println("PASS 162 process loss after final receipt rechecks live countdown and playlist without replay");
    }
    static void policy(PlaylistCreation158 t)throws Exception{
        t.seed("mine","A");
        for(String bad:List.of("假设"+SHORT,"不要"+SHORT,"怎么"+SHORT,"“"+SHORT+"”",
                SHORT.replace("再设","别设"),SHORT.replace("30","721"),SHORT.replace("30","0"),SHORT+"，再改成15分钟后暂停",
                NAMED.replace("再设","不要再设"),NAMED.replace("选中的歌加到","选中的歌不要加到"),NAMED+"然后播放")){
            var task=new AgentTask(bad);
            t.check(task.draft==null&&!task.hasWrites(),"unsafe composite enabled "+task.required+" for "+bad);
        }
        for(String goal:List.of("推荐五首爵士，让我挑两首加入《夜晚 R&B》歌单，然后设置半小时后暂停",
                "挑两首通勤爵士，加入歌单《夜晚 R&B》，接着设置三十分钟的睡眠定时器，别播放")){
            t.turn(goal);
            t.check(t.form!=null&&t.form.expectedCount==2&&t.form.title.contains("30 分钟")&&"jazz".equals(t.env.style),"paraphrase/genre");
            t.choose((int[])null);
        }
        t.check(t.env.timerWrites==0&&t.env.playlistWrites==0,"policy test changed state");
        System.out.println("PASS 162 negation, quoted examples, conflicting timers, invalid range and paraphrase");
    }
    public static void main(String[] args)throws Exception{
        fakeHttps();
        for(Scenario run:List.<Scenario>of(AgentPlaylistTimer162::handset,AgentPlaylistTimer162::candidateScope,
                 AgentPlaylistTimer162::named,AgentPlaylistTimer162::targets,AgentPlaylistTimer162::missingTimer,
                 AgentPlaylistTimer162::mismatch,AgentPlaylistTimer162::unknown,AgentPlaylistTimer162::changed,AgentPlaylistTimer162::lost,
                 AgentPlaylistTimer162::ackLost,AgentPlaylistTimer162::finishingCrash,AgentPlaylistTimer162::policy)){
            reset();var t=new PlaylistCreation158();
            try{
                var queue=List.copyOf(t.env.queue);
                run.run(t);
                t.check(t.env.creates==0&&t.env.writes==0&&queue.equals(t.env.queue)&&t.env.playbackChanges==0
                        &&t.env.favoriteWrites==0&&bodies.isEmpty(),"unrelated mutation or provider calls");
            }finally{t.runtime.shutdown();}
        }
    }
}
