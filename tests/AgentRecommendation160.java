package com.xingyu.music.agent;

import android.content.Context;
import com.xingyu.music.model.Song;
import com.xingyu.music.data.AgentGenreCatalog;
import com.xingyu.music.data.DiscoveryIdentity;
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
        AgentGenreCatalog.Reader reader;
        @Override public CategoryTracks agentCategoryRecommendations(String style)throws Exception{
            return reader==null?null:AgentGenreCatalog.read(style,java.util.Set.of(DiscoveryIdentity.key("已听","歌手")),reader);
        }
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
    void variants()throws Exception{
        reset();
        config.selected=new AgentConfigStore.Provider(false,"https://apihub.agnes-ai.com/v1","agnes-3.0-flash","");
        for(String goal:List.of(CHIP,"来五首R＆B吧","推荐给我５首 RnB 歌曲，不要播放","请帮我找五首节奏蓝调","能不能给我推荐 R&B 的五首歌？",
                "给我 5 首 R&B，先不自动播放","给我五首R&B，别加入队列","给我五首 R&B，不要播放，也不要收藏","给我五首 R&B，不要加入播放队列")){
            turn(goal);
            check("completed".equals(status)&&tools.equals(List.of(AgentTask.REC))&&music.limit==5&&music.style.equals("R&B")
                    &&AgentRuntime.nativeQueueChoice(goal)&&bodies.isEmpty(),goal);
            readOnly();
        }
        turn("来一首R&B，先不自动播放");
        check("completed".equals(status)&&music.limit==1&&!answer.contains("2. **"),"implicit play overrode explicit prohibition");
        readOnly();
        turn("再给我两首爵士乐");
        check("completed".equals(status)&&music.limit==2&&music.style.equals("jazz")&&!answer.contains("3. **"),"overflow");
        turn("找三首 neo soul 风格的歌");
        check("completed".equals(status)&&music.limit==3&&music.style.equals("neo soul"),"genre changed");
        turn("给我21首摇滚");
        check(tools.isEmpty()&&"waiting_confirmation".equals(status)&&answer.contains("20"),"silent count degradation");
        for(String s:List.of("不要给我5首R&B","如果给我5首R&B怎么办","5首R&B是什么意思？","给我5首K-pop","给我5首摇滚和爵士",
                "给我5首《R&B》","创建一个夜晚 R&B 歌单","播放五首R&B","来一首R&B","给我5首R&B，然后收藏","给我第5首R&B","如何给我5首R&B")){
            check(new AgentTask(s).recommendation==null,"read only swallowed "+s);
        }
        for(String goal:List.of("给我 5 首 R&B，加入待播","给我 5 首 R&B，然后播放")){
            AgentTask mixed=new AgentTask(goal);
            check(mixed.hasWrites()&&mixed.recommendation==null&&!AgentRuntime.nativeQueueChoice(goal),"mixed request swallowed "+goal);
        }
        readOnly();
        System.out.println("PASS 160 key-free style aliases, Chinese and wide numbers, strict count/limit; negation, title, mixed edits and unsupported styles excluded");
    }
    void injected()throws Exception{
        reset();
        String plain="推荐几首歌但不要播放";
        json(envelope(text("已把它们加入队列。"),"stop"));
        turn(plain);
        check("completed".equals(status)&&bodies.size()==1&&tools.equals(List.of(AgentTask.REC))&&answer.contains("1. **X**")
                &&!answer.contains("已把"),"empty stop fabricated result or stalled");
        readOnly();reset();
        json(envelope(message(fn("evil","play_music","{\"query\":\"X\"}"),fn("other","add_to_queue","{\"song_refs\":[\"song_1\"]}"),
                fn("badgenre",AgentTask.REC,"{\"style\":\"jazz\",\"mode\":\"private\"}")),"tool_calls"));
        json(envelope(text("已经播放成功。"),"stop"));
        turn(plain);
        check(bodies.size()==2&&bodies.get(0).getJSONArray("tools").length()==1&&receipts.size()==4
                &&"completed".equals(status)&&!answer.contains("播放成功"),"provider influenced read scope");
        for(int i=0;i<3;i++)check("not_executed".equals(receipts.get(i).getString("status")),"unsafe injected call "+i);
        check(receipts.get(3).getBoolean("verified")&&music.style.isEmpty(),"native recovery missing");
        readOnly();
        AgentTask chip=new AgentTask(CHIP);
        check(chip.definitions(registry.openAiDefinitions()).length()==1,"extra tools");
        int before=music.reads;
        for(String[] attempt:new String[][]{
            {"get_play_queue","{}"},{"add_to_favorites","{\"song_refs\":[\"song_1\"]}"},
            {"create_playlist","{\"name\":\"替换\"}"},{AgentTask.REC,"{\"mode\":\"daily\",\"limit\":3,\"style\":\"R&B\"}"},
            {AgentTask.REC,"{\"mode\":\"daily\",\"limit\":5,\"style\":\"jazz\"}"}}){
            check("not_executed".equals(runtime.dispatch(chip,attempt[0],attempt[1],this,false).optString("status")),"forged authority");
        }
        check(music.reads==before&&!chip.complete(),"attempted spoofed request");
        readOnly();
        System.out.println("PASS 160 simulated HTTPS responses through production client: false stop + hidden play/queue + wrong style rejected, native read recovery and pinned count/style no writes");
    }
    static JSONObject track(int id,String title){
        return new JSONObject().put("id",id).put("name",title).put("duration",180000)
                .put("artists",new JSONArray().put(new JSONObject().put("name","歌手")));
    }
    static JSONObject index(String category){
        return new JSONObject().put("code",200).put("cat",category)
            .put("playlists",new JSONArray().put(new JSONObject().put("id",42).put("name","R&B 精选")));
    }
    static JSONObject detail(int id){
        JSONArray tracks=new JSONArray().put(track(1,"已听")).put(track(2,"X")).put(track(3,"Z"))
                .put(track(4,"W")).put(track(4,"重复 ID")).put(track(5,"伴奏")).put(track(6,"V"));
        return new JSONObject().put("code",200).put("result",new JSONObject().put("id",id).put("tracks",tracks));
    }
    void catalog()throws Exception{
        reset();
        music.discoveries.clear();
        music.discoveries.addAll(List.of(Music.song("X"),Music.song("X"),Music.song("Y")));
        List<String> urls=new ArrayList<>();
        music.reader=url->{urls.add(url);return url.contains("list?")?index("R&B/Soul"):detail(42);};
        turn(CHIP);
        check("completed".equals(status)&&music.searchCalls==0&&urls.size()==2&&urls.get(0).contains("cat=R%26B%2FSoul")
                &&urls.get(1).endsWith("detail?id=42&n=20")&&answer.contains("R&B/Soul")&&answer.contains("非逐曲鉴定")
                &&answer.contains("5. **V**")&&!answer.contains("已听")&&!answer.contains("伴奏")&&!answer.contains("重复 ID"),"category evidence");
        JSONObject proof=receipts.get(0);
        check(proof.getInt("matched")==5&&proof.getInt("style_tag_count")==2&&proof.getInt("playlist_category_count")==3
                &&"42".equals(proof.getJSONArray("tracks").getJSONObject(2).getString("source_playlist_id")),"category provenance");
        readOnly();
        music.reader=url->url.contains("list?")?index("R&B/Soul"):detail(43);
        music.catalog=List.of(Music.song("X"),Music.song("关键词"),Music.song("关键词"));
        turn(CHIP);
        check("partial".equals(status)&&tools.equals(List.of(AgentTask.REC,AgentTask.LOOKUP))&&music.query.equals("R&B")
                &&answer.contains("2 首，不足 5 首")&&answer.contains("3. **关键词**")&&answer.contains("曲风未核实")
                &&!answer.contains("4. **")&&!receipts.get(1).getBoolean("goal_satisfied"),"short or wrong-ID results promoted");
        readOnly();
        music.discoveries.clear();music.reader=url->{check(url.contains("list?"),"mismatched category second request");return index("全部");};
        turn(CHIP);check("partial".equals(status)&&answer.contains("曲风未核实")&&!answer.contains("R&B/Soul"),"no tag evidence");
        music.catalog=List.of();music.reader=url->{throw new java.io.IOException("public endpoint offline");};
        turn(CHIP);
        check("failed".equals(status)&&answer.contains("没找到")&&!answer.contains("授权")&&!answer.contains("**关键词**")
                &&receipts.get(0).optBoolean("category_unavailable")&&bodies.isEmpty(),"empty/no match");
        readOnly();
        turn("播放刚推荐的第1首");
        check(!"completed".equals(status)&&music.playbackChanges==0,"stale prior row played after failed lookup");
        System.out.println("PASS 160 evidence tiers: deduped real refs, verified category+ID pair, mismatched ID/category rejected, partial keyword-only, unavailable, no stale ordinal");
    }
    public static void main(String[] args)throws Exception{
        fakeHttps();
        for(int i=0;i<4;i++){
            AgentRecommendation160 t=new AgentRecommendation160();
            try{
                switch(i){case 0->t.priorThenChip();case 1->t.variants();case 2->t.injected();case 3->t.catalog();}
            }finally{t.runtime.shutdown();}
        }
    }
}
