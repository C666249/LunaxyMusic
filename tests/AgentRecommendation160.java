package com.xingyu.music.agent;

import android.content.Context;
import com.xingyu.music.model.Song;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.json.*;
import static com.xingyu.music.agent.AgentNativeWire157.*;

/** Real composer normalizer, Agent runtime + registry + JSON client. Fake HTTP and music ports. */
final class AgentRecommendation160 implements AgentRuntime.Listener {
    static final String CHIP="给我 5 首 R&B";
    static final class Music extends FakeMusicEnv {
        int reads,limit;
        String mode,style,query;
        boolean down;
        List<Song> catalog=List.of();
        @Override public List<Song> agentRecommendations(String mode,int limit,String style){
            reads++;this.limit=limit;this.mode=mode;this.style=style;
            if(down)throw new IllegalStateException("推荐暂不可用");
            return discoveries; // Deliberately return too many, too few or duplicate candidates in some tests.
        }
        @Override public List<Song> agentSearchCatalog(String query,int limit){
            searchCalls++;this.query=query;return catalog;
        }
    }
    final Context ctx=new Context();
    final AgentConfigStore config=new AgentConfigStore();
    final Music music=new Music();
    final AgentToolRegistry registry=new AgentToolRegistry(ctx,music);
    final AgentRuntime runtime=new AgentRuntime(ctx,config,registry);
    final List<String> tools=new ArrayList<>();
    final List<JSONObject> receipts=new ArrayList<>();
    String status,answer;
    JSONObject plan;
    public void onTaskProgress(String json){plan=new JSONObject(json);}
    public void onTaskOutcome(String s){status=s;}
    public void onToolStart(String name,String args){tools.add(name);}
    public void onToolResult(String name,boolean ok,String result){receipts.add(new JSONObject(result));}
    public void onStatus(String s){}
    public void onAssistant(String s){answer=s;}
    public void onError(String s){answer=s;}
    public void onChoice(AgentRuntime.ChoiceForm f){throw new AssertionError("Unexpected choice: "+f.title);}
    void turn(String goal)throws Exception{
        String clean=AgentFollowUpAuthorization.contextualRequest(goal,answer);
        status=answer=null;plan=null;tools.clear();receipts.clear();
        runtime.sendCancellable(clean,this).get(10,TimeUnit.SECONDS);
    }
    void check(boolean ok,String why){
        expect(ok,why+" status="+status+" tools="+tools+" POST="+bodies.size()+" answer="+answer);
    }
    void readOnly(){
        check(music.playbackChanges==0&&music.favoriteWrites==0&&music.writes==0&&music.playlistWrites==0
                &&music.queueReads==0&&music.timer==0&&music.playing==music.queue.get(0),"read became a mutation or queue read");
    }
    void priorThenChip()throws Exception{
        reset();
        json(envelope(message(fn("history",AgentTask.RECENT,"{}"),fn("profile",AgentTask.PROFILE,"{}")),"tool_calls"));
        json(envelope(text("已经看过最近的听歌记录。"),"stop"));
        turn("分析最近常听");
        check("completed".equals(status)&&tools.equals(List.of(AgentTask.RECENT,AgentTask.PROFILE)),"analysis");
        reset();
        json(envelope(text("我来为你搜索歌曲，请稍等。"),"stop"));
        turn(CHIP);
        AgentTask snapshot=new AgentTask(CHIP);
        System.out.println("GOAL="+CHIP+" required="+snapshot.required+" POST="+bodies.size()
            +" sentTools="+(!bodies.isEmpty()&&bodies.get(0).has("tools"))+" tools="+tools+" "+status+" "+answer);
        check("completed".equals(status)&&tools.equals(List.of(AgentTask.REC))&&music.reads==1&&music.searchCalls==0,"chip did not resolve directly");
        check(AgentRuntime.nativeQueueChoice(CHIP)&&bodies.isEmpty()&&!snapshot.useHistory(),"re-entered chat or key gate");
        check(snapshot.required.equals(java.util.Set.of(AgentTask.DISCOVER))&&!snapshot.hasWrites(),"wrong goal");
        check(music.limit==5&&"daily".equals(music.mode)&&"R&B".equals(music.style),"wrong bound request");
        check(answer.contains("R&B")&&answer.contains("1. **X**")&&answer.contains("5. **V**")&&!answer.contains("授权"),"unbound list");
        check("verified".equals(plan.getJSONObject(AgentTask.DISCOVER).getString("state"))
                &&receipts.get(0).getBoolean("verified")&&receipts.get(0).getInt("matched")==5,"missing evidence");
        readOnly();
        reset();turn("播放刚推荐的第3首");
        check("completed".equals(status)&&music.playbackChanges==1&&"Z".equals(music.playing.sourceId)&&bodies.isEmpty(),"wrong displayed ordinal");
        System.out.println("PASS 160 profile → actual chip: pinned mode/style/count, no provider roundtrip; explicit next turn plays only displayed third");
    }
    public static void main(String[] args)throws Exception{
        fakeHttps();
        AgentRecommendation160 replay=new AgentRecommendation160();
        try{replay.priorThenChip();}finally{replay.runtime.shutdown();}
    }
}
