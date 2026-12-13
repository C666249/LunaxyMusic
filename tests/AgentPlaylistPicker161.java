package com.xingyu.music.agent;

import com.xingyu.music.model.ImportedPlaylist;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.json.JSONObject;
import static com.xingyu.music.agent.AgentNativeWire157.*;
import static com.xingyu.music.agent.PlaylistCreation158.*;

/** Replays the device's composer text. Scripted HTTPS responses are not a provider transcript. */
final class AgentPlaylistPicker161 {
    static final String ASK="推荐几首适合夜晚听的 R&B，让我点选。选完后，把选中的歌加到「夜晚 R&B」歌单。如果已有同名歌单，就用已有的，不要重复创建，也不要播放。";
    static final String JAZZ="给我五首爵士，让我挑选，选好后，把我选的歌曲加入歌单《夜晚 R&B》，别播放。";
    static void recordedShape(){
        reset();
        json(envelope(message(fn("r1",AgentTask.REC,"{\"mode\":\"private\",\"style\":\"R&B\"}"),
                fn("list","list_playlists","{}")),"tool_calls"));
        json(envelope(message(fn("r2",AgentTask.REC,"{\"mode\":\"private\",\"style\":\"夜晚 R&B\"}"),
                fn("s1",AgentTask.LOOKUP,"{\"query\":\"R&B\"}"),
                fn("s2",AgentTask.LOOKUP,"{\"query\":\"夜晚 R&B\"}"),
                fn("profile",AgentTask.PROFILE,"{}")),"tool_calls"));
        for(int i=0;i<3;i++)json(envelope(text("没有找到歌曲。"),"stop"));
    }
    static void category(PlaylistCreation158 t){
        t.env.category=new AgentEnvironment.CategoryTracks("R&B/Soul","42",List.copyOf(t.env.discoveries));
        t.env.discoveries.clear();
    }
    static void exact(PlaylistCreation158 t)throws Exception{
        t.seed("mine","A");category(t);
        recordedShape();
        t.turn(AgentFollowUpAuthorization.contextualRequest(ASK,"上一条不是操作建议"));
        AgentTask goal=new AgentTask(ASK);
        System.out.println("V161 prompt replay: required="+goal.required+" draft="+(goal.draft!=null)
                +" selection="+(goal.selection!=null)+" POST="+bodies.size()+" tools="+t.tools+" form="+(t.form!=null)+" outcome="+t.status+" "+t.answer);
        t.check(AgentRuntime.nativeQueueChoice(ASK)&&goal.draft!=null&&goal.draft.discovery!=null
                &&goal.required.contains(AgentPlaylistDraft.BIND)&&!goal.required.contains(AgentPlaylistDraft.CREATE)
                &&!goal.permitted(AgentPlaylistDraft.ADD,new JSONObject())
                &&!goal.permitted(AgentPlaylistDraft.CREATE,new JSONObject())
                &&!goal.permitted("play_music",new JSONObject()),"incorrect authority");
        t.check(t.form!=null&&t.form.multiple&&t.form.labels.size()==5&&t.form.title.contains("已有《夜晚 R&B》")
                &&t.form.labels.get(0).contains("R&B/Soul 分类歌单")&&"waiting_confirmation".equals(t.status)
                &&t.env.playlistWrites==0&&keys(t.fetch("mine")).equals(List.of("A")),"expected real picker before writes");
        t.check("daily".equals(t.env.mode)&&"R&B".equals(t.env.style)&&t.env.categoryReads==1&&t.env.recommendations==1
                &&t.tools.equals(List.of(AgentTask.REC))&&bodies.isEmpty(),"wrong discovery / unnecessary model round trips");
        var old=t.form;
        t.choose(2,0);
        t.check("completed".equals(t.status)&&t.env.playlistWrites==1&&keys(t.fetch("mine")).equals(List.of("Z","X","A"))
                &&t.tools.equals(List.of(AgentTask.REC,AgentPlaylistDraft.GET,AgentPlaylistDraft.ADD,AgentPlaylistDraft.GET))
                &&t.receipts.stream().allMatch(r->r.optBoolean("verified"))&&t.answer.contains("新增 2 首"),"write/readback");
        System.out.println("PASS 161: "+t.tools+" "+t.answer);
        t.runtime.choose(old,new int[]{4},t).get(5,TimeUnit.SECONDS);
        t.check("rejected".equals(t.status)&&t.env.playlistWrites==1,"double submit");
        t.turn(ASK);t.choose(0,2);
        t.check("completed".equals(t.status)&&t.env.playlistWrites==1&&!t.tools.contains(AgentPlaylistDraft.ADD)
                &&keys(t.fetch("mine")).equals(List.of("Z","X","A"))&&t.answer.contains("已在"),"already present rewrote list");
    }
    static void variants(PlaylistCreation158 t)throws Exception{
        t.config.selected=new AgentConfigStore.Provider(false,"https://apihub.agnes-ai.com/v1","agnes-3.0-flash","");
        t.seed("mine","A");
        t.turn(JAZZ);
        t.check(t.form!=null&&t.form.multiple&&t.form.expectedCount==0&&"jazz".equals(t.env.style)&&t.env.categoryReads==0
                &&t.env.playlistWrites==0,"genre should come from recommendation, not quoted playlist");
        t.choose(1);
        t.check("completed".equals(t.status)&&keys(t.fetch("mine")).equals(List.of("Y","A")),"user may pick only a subset");
        t.env.discoveries.set(3,FakeMusicEnv.song("午夜"));
        t.turn(ASK);
        t.check(t.form.labels.get(0).contains("午夜")&&t.form.labels.get(1).contains("X"),"missing title scene hint");
        t.choose((int[])null);
        t.check("cancelled".equals(t.status)&&t.env.playlistWrites==1,"cancel wrote");
        t.env.discoveries.clear();t.env.discoveries.add(FakeMusicEnv.song("A"));
        t.turn(JAZZ);
        t.check(t.form==null&&!"completed".equals(t.status)&&t.answer.contains("不足 5 首")&&t.env.playlistWrites==1,"candidate count silently lowered");
        System.out.println("PASS 161 key-free paraphrase, independent genre/target, scene order, count and cancellation");
    }
    static void unavailable(PlaylistCreation158 t)throws Exception{
        t.turn(ASK);
        t.check(t.form==null&&!"completed".equals(t.status)&&t.answer.contains("没找到")&&t.env.recommendations==0,"missing target");
        t.env.store().savePlaylist(new ImportedPlaylist("imp",NAME,"qq",List.of(FakeMusicEnv.song("A")),3456L));
        t.turn(ASK);t.check(t.form==null&&!"completed".equals(t.status)&&t.env.recommendations==0,"imported-only target");
        t.env.store().removePlaylist("imp");t.seed("mine","A");
        t.env.discoveries.clear();
        t.turn(ASK);
        t.check("failed".equals(t.status)&&t.form==null&&t.env.categoryReads==1&&t.answer.contains("没有找到"),"empty discovery");
        t.env.category=new AgentEnvironment.CategoryTracks("爵士","42",List.of(FakeMusicEnv.song("Y")));
        t.turn(ASK);
        t.check("failed".equals(t.status)&&t.form==null&&t.env.categoryReads==2&&t.env.playlistWrites==0,"wrong category accepted");
        t.env.discoveryFailed=true;t.env.category=null;
        t.turn(ASK);t.check("failed".equals(t.status)&&t.form==null&&t.env.categoryReads==3&&t.env.playlistWrites==0,"both services unavailable");
        t.env.category=new AgentEnvironment.CategoryTracks("R&B/Soul","42",List.of(FakeMusicEnv.song("Z")));
        t.turn(ASK);
        t.check(t.form!=null&&t.form.labels.size()==1&&t.env.categoryReads==4&&t.receipts.get(0).optBoolean("primary_unavailable")
                &&t.env.playlistWrites==0,"valid alternate category not recovered");
        t.choose(0);
        t.check("completed".equals(t.status)&&t.env.playlistWrites==1&&keys(t.fetch("mine")).equals(List.of("Z","A")),"alternate not linked");
        System.out.println("PASS 161 missing/imported target, empty/mismatched catalog, failed primary and verified alternate");
    }
    static void delayed(PlaylistCreation158 t)throws Exception{
        t.seed("mine","A");category(t);
        for(boolean cancel:List.of(false,true)){
            var started=new CountDownLatch(1);var resume=new CountDownLatch(1);
            t.env.duringCategory=()->{
                started.countDown();
                try{if(!resume.await(5,TimeUnit.SECONDS))throw new AssertionError("test release timed out");}
                catch(InterruptedException e){Thread.currentThread().interrupt();}
            };
            var future=t.runtime.sendCancellable(ASK,t);
            try{
                t.check(started.await(5,TimeUnit.SECONDS)&&t.form==null&&t.env.playlistWrites==0&&!future.isDone(),"premature chooser or write");
                if(cancel)t.runtime.invalidateChoices();
            }finally{resume.countDown();}
            future.get(5,TimeUnit.SECONDS);
            t.check((cancel?t.form==null:t.form!=null&&t.runtime.ownsChoice(t.form))&&t.env.playlistWrites==0,"late picker after invalidation");
            if(!cancel)t.choose((int[])null);
        }
        System.out.println("PASS 161 delayed category presents only when ready; invalidation suppresses stale picker");
    }
    static void collision(PlaylistCreation158 t)throws Exception{
        t.seed("first","A");t.seed("second","B","C");
        t.turn(ASK);t.choose(1,3);
        t.check(t.form!=null&&!t.form.multiple&&t.form.labels.size()==2&&t.env.playlistWrites==0,"unresolved duplicate target");
        t.choose(t.form.labels.get(0).contains("1 首")?0:1);
        t.check("completed".equals(t.status)&&keys(t.fetch("first")).equals(List.of("Y","W","A"))
                &&keys(t.fetch("second")).equals(List.of("B","C")),"wrong target");
        t.env.store().removePlaylist("second");
        t.turn(ASK);t.env.store().removePlaylist("first");t.choose(0);
        t.check(!"completed".equals(t.status)&&t.env.playlistWrites==1&&t.env.agentPlaylists().isEmpty(),"target deleted while waiting");
        System.out.println("PASS 161 duplicate names require target choice, deleted destination never recreated");
    }
    static void evidence(PlaylistCreation158 t)throws Exception{
        t.seed("mine","A");t.env.loseAck=true;
        t.turn(ASK);t.choose(2,0);
        t.check("completed".equals(t.status)&&t.env.playlistWrites==1&&t.receipts.get(3).optBoolean("reconciled"),"lost ack replay");
        t.env.loseAck=false;t.env.badRead=true;t.turn(ASK);t.choose(3);
        t.check("partial".equals(t.status)&&t.env.playlistWrites==2,"wrong final order reported complete");
        t.env.badRead=false;t.resumeFresh();
        t.check(!"completed".equals(t.status)&&t.tools.equals(List.of(AgentPlaylistDraft.GET))&&t.env.playlistWrites==2,"restart rewrote");
        var list=t.fetch("mine");Collections.reverse(list.songs);t.env.store().setPlaylistSongOrder(list.id,list.songs);
        t.resumeFresh();
        t.check("completed".equals(t.status)&&t.tools.equals(List.of(AgentPlaylistDraft.GET))&&t.env.playlistWrites==2,"restart did not reconcile");
        System.out.println("PASS 161 missing acknowledgment and conflicting order: read-only after restart, no second write");
    }
    static void authority(PlaylistCreation158 t)throws Exception{
        t.seed("mine","A");
        for(String example:List.of("不要"+ASK,"假设"+ASK,"只解释："+ASK,"“"+ASK+"”",
                ASK.replace("不要重复创建","不用已有歌单，要新建"),ASK.replace("也不要播放","然后播放"),
                JAZZ.replace("爵士","未识别的曲风"),JAZZ.replace("加入歌单","不要加入歌单"))){
            var goal=new AgentTask(example);
            t.check(goal.draft==null&&!goal.hasWrites(),"unbound picker granted writes: "+example+" "+goal.required);
        }
        t.turn(JAZZ.replace("爵士","未识别的曲风"));
        t.check("waiting_confirmation".equals(t.status)&&t.form==null&&t.env.playlistWrites==0&&t.tools.isEmpty(),
                "unsupported picker fell back to a model write");
        System.out.println("PASS 161 unresolved, hypothetical, negated or mixed transfer never grants free-form writes");
    }
    public static void main(String[] args)throws Exception{
        fakeHttps();
        for(Scenario run:List.<Scenario>of(AgentPlaylistPicker161::exact,AgentPlaylistPicker161::variants,
                AgentPlaylistPicker161::unavailable,AgentPlaylistPicker161::delayed,AgentPlaylistPicker161::collision,
                AgentPlaylistPicker161::evidence,AgentPlaylistPicker161::authority)){
            var t=new PlaylistCreation158();reset();
            var playing=t.env.playing;var queue=List.copyOf(t.env.queue);
            try{
                run.run(t);
                t.check(bodies.isEmpty()&&t.env.searchCalls==0&&t.env.creates==0&&t.env.writes==0
                        &&t.env.playbackChanges==0&&playing==t.env.playing&&t.env.queue.equals(queue)
                        &&t.env.timer==0&&t.env.favoriteWrites==0,"unexpected side effect / unbounded model query");
            }finally{t.runtime.shutdown();}
        }
    }
}
