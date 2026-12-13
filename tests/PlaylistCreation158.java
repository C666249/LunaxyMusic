package com.xingyu.music.agent;
import android.content.Context;
import com.xingyu.music.data.LibraryStore;
import com.xingyu.music.model.ImportedPlaylist;
import com.xingyu.music.model.Song;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.json.*;
import static com.xingyu.music.agent.AgentNativeWire157.*;

final class PlaylistCreation158 implements AgentRuntime.Listener {
    static final String CHIP="创建一个夜晚 R&B 歌单";
    final Context context=new Context();
    final AgentConfigStore config=new AgentConfigStore();
    final StoreEnv env=new StoreEnv();
    final AgentToolRegistry registry=new AgentToolRegistry(context,env);
    final AgentRuntime runtime=new AgentRuntime(context,config,registry);
    final class StoreEnv extends FakeMusicEnv {
        int creates,recommendations,timerWrites;
        boolean timerDisconnected,hideTimer,loseTimerAck;
        @Override public JSONObject agentPlaybackState(){
            return super.agentPlaybackState().put("connected",!timerDisconnected);
        }
        @Override public long agentSleepTimerRemainingMs(){return hideTimer?0:timer;}
        @Override public void agentSetSleepTimerMinutes(int minutes){
            timerWrites++;super.agentSetSleepTimerMinutes(minutes);
            if(loseTimerAck)throw new IllegalArgumentException("timer acknowledged too late");
        }
        boolean ignoreAdd,ignoreCreation,badRead,lateCollision,loseAck,swapGeneration;
        String query,style,mode;
        int categoryReads;
        AgentEnvironment.CategoryTracks category;
        Runnable duringCategory;
        boolean discoveryFailed;
        @Override public CategoryTracks agentCategoryRecommendations(String style){
            categoryReads++;
            if(duringCategory!=null)duringCategory.run();
            return category;
        }
        @Override public List<Song> agentSearchCatalog(String q,int limit){query=q;return super.agentSearchCatalog(q,limit);}
        @Override public List<Song> agentRecommendations(String mode,int limit,String tag){
            recommendations++;style=tag;this.mode=mode;
            if(discoveryFailed)throw new IllegalStateException("发现服务暂不可用");
            return super.agentRecommendations(mode,limit);
        }
        LibraryStore store(){return new LibraryStore(context);}
        public List<ImportedPlaylist> agentPlaylists(){
            return store().playlists();
        }
        public List<ImportedPlaylist> agentCreatePlaylist(String name){creates++;
            if(ignoreCreation)return List.of(new ImportedPlaylist("spoof",name,"local",List.of()));
            var created=store().createPlaylist(name);
            if(lateCollision)onEdit=()->store().renamePlaylist(created.get(0).id,"其他标题");
            return created;}
        public List<ImportedPlaylist> agentAddSongsToPlaylist(String id,List<Song> songs){
            playlistWrites++;
            if(ignoreAdd)return List.of(new ImportedPlaylist(id,"伪造","local",songs));
            var result=store().addSongsToPlaylist(id,songs);
            if(loseAck){
                if(swapGeneration){
                    var list=fetch(id);
                    store().savePlaylist(new ImportedPlaylist(id,list.name,"local",list.songs,list.importedAt+1));
                }
                throw new IllegalStateException("transport failed after persistence");
            }
            return result;
        }
    }
    String status,answer;
    final List<String> tools=new ArrayList<>();
    final List<JSONObject> receipts=new ArrayList<>();
    final List<JSONObject> plans=new ArrayList<>();
    public void onTaskProgress(String steps){plans.add(new JSONObject(steps));}
    AgentRuntime.ChoiceForm form;
    void resumeFresh()throws Exception{
        status=answer=null;tools.clear();receipts.clear();plans.clear();form=null;
        var fresh=new AgentRuntime(context,config,new AgentToolRegistry(context,env));
        try{fresh.sendCancellable("继续上次任务",this).get(10,TimeUnit.SECONDS);}
        finally{fresh.shutdown();}
    }
    public void onTaskOutcome(String s){status=s;}
    public void onToolStart(String name,String args){tools.add(name);}
    public void onToolResult(String name,boolean ok,String result){
        receipts.add(new JSONObject(result));
        if(ok&&name.equals("add_songs_to_playlist")&&env.badRead){
            var list=env.store().playlists().get(0);
            Collections.reverse(list.songs);
            env.store().setPlaylistSongOrder(list.id,list.songs);
        }
    }
    public void onStatus(String s){}
    public void onAssistant(String s){answer=s;}
    public void onError(String s){answer=s;}
    public void onChoice(AgentRuntime.ChoiceForm f){form=f;}
    void turn(String goal)throws Exception{
        status=answer=null;tools.clear();receipts.clear();plans.clear();form=null;
        runtime.sendCancellable(goal,this).get(10,TimeUnit.SECONDS);
    }
    void choose(int... picked)throws Exception{
        var f=form;form=null;status=answer=null;
        runtime.choose(f,picked,this).get(10,TimeUnit.SECONDS);
    }
    static void search(String query) {
        json(envelope(message(fn("catalog-A","search_music_catalog",new JSONObject().put("query",query).toString())),"tool_calls"));
    }
    static void noCall(){json(envelope(text("已为你创建歌单"),"stop"));}
    void exact()throws Exception{
        reset();search("夜晚 R&B");noCall();noCall();
        turn(CHIP);
        AgentTask task=new AgentTask(CHIP);
        List<String> sent=new ArrayList<>();
        for(Object def:bodies.get(0).getJSONArray("tools"))sent.add(((JSONObject)def).getJSONObject("function").getString("name"));
        System.out.println("GOAL="+CHIP+" required="+task.required+" edges="+task.state.getJSONObject("dependencies")
                +" initial_schema="+sent+" POST="+bodies.size()+" tools="+tools+" status="+status+" "+answer);
        check(form!=null&&form.multiple&&form.title.contains("夜晚 R&B")&&form.labels.size()==5,"no native candidates");
        check(sent.size()==2&&sent.contains(AgentTask.LOOKUP)&&sent.contains(AgentTask.REC)&&bodies.size()==1,"unexpected initial tools / extra model calls");
        check(env.creates==0&&env.playlistWrites==0&&"waiting_confirmation".equals(status),"premature write");
        var f=form;choose(2,0);
        check("completed".equals(status)&&env.creates==1&&env.playlistWrites==1&&bodies.size()==1,"missing native continuation");
        check(tools.equals(List.of(AgentTask.LOOKUP,"create_playlist","add_songs_to_playlist","get_playlist")),"missing trace");
        check(receipts.stream().allMatch(r->r.optBoolean("verified"))&&plans.get(plans.size()-1).length()==4,"not fully verified");
        ImportedPlaylist actual=env.store().playlists().get(0);
        check(actual.name.equals("夜晚 R&B")&&actual.songs.size()==2&&actual.songs.get(0).sourceId.equals("Z")
                &&actual.songs.get(1).sourceId.equals("X"),"fresh LibraryStore round-trip");
        check(receipts.get(1).getJSONObject("playlist").getString("playlist_id").equals(actual.id)
              &&receipts.get(3).getJSONObject("playlist").getString("playlist_id").equals(actual.id),"wrong destination");
        check(answer.contains("新增 2 首")&&!answer.contains("未完成")&&!answer.contains("已为你创建歌单"),"unsupported final claim");
        System.out.println("PASS 158 configured chip: "+tools+" → restored LibraryStore "+actual.name+" [Z,X], verified, one HTTPS request");
        runtime.choose(f,new int[]{4},this).get(10,TimeUnit.SECONDS);
        check("rejected".equals(status)&&env.playlistWrites==1,"double tap");
        tools.clear();receipts.clear();
        reset();search("夜晚 R&B");turn(CHIP);
        check(form!=null,"missing repeat picker");
        choose(1);
        check("completed".equals(status)&&env.creates==1&&env.playlistWrites==2,"existing playlist did not advance to adding selected song");
        check(tools.equals(List.of(AgentTask.LOOKUP,"get_playlist","add_songs_to_playlist","get_playlist"))
            &&receipts.stream().allMatch(r->r.optBoolean("verified"))&&bodies.size()==1,"unexpected reuse trace");
        var after=env.store().playlists();
        check(after.size()==1&&after.get(0).id.equals(actual.id)&&keys(after.get(0)).equals(List.of("Y","Z","X")),"wrong row or lost old songs");
        check(answer.contains("复用")&&answer.contains("新增 1 首")&&!answer.contains("创建歌单：已核验")&&
                !answer.contains("未完成"),"false claim: newly created an existing list");
        System.out.println("PASS 159 exact rerun: "+tools+" → same ID [Y,Z,X], no extra create or model call");
        reset();search("R&B");turn(CHIP);
        check(form.title.contains("已有《夜晚 R&B》"),"ambiguous picker intent");choose(1,0,2);
        check("completed".equals(status)&&env.creates==1&&env.playlistWrites==2&&!tools.contains("add_songs_to_playlist")
                &&answer.contains("已在")&&keys(env.store().playlists().get(0)).equals(List.of("Y","Z","X")),"already satisfied must not reorder or mutate");
        System.out.println("PASS 159 no-op: "+tools+"; all selected already exist; no writes");
    }
    static List<String> keys(ImportedPlaylist list){
        return list.songs.stream().map(s->s.sourceId).toList();
    }
    void check(boolean ok,String why){
        expect(ok,why+" status="+status+" tools="+tools+" answer="+answer+" receipts="+receipts);
    }
    void alternate()throws Exception{
        reset();noCall();turn("请帮我新建一份深夜爵士歌单吧");
        check(form!=null&&"深夜爵士".equals(env.query)&&env.searchCalls==1&&env.creates==0&&bodies.size()==1,"promise fallback used assistant data");
        choose((int[])null);check("cancelled".equals(status)&&env.creates==0,"cancel wrote");
        reset();search("爵士");turn("给我做个含两首歌的通勤爵士歌单");
        check(form!=null&&form.expectedCount==2&&form.title.contains("通勤爵士"),"count ignored");
        choose(1);check(form!=null&&form.expectedCount==2&&env.creates==0,"short selection wrote");
        choose(1,3);check("completed".equals(status)&&env.store().playlists().get(0).songs.size()==2,"confirmed count");
        reset();turn("创建一个歌单");check(form==null&&"waiting_confirmation".equals(status)&&bodies.isEmpty()&&env.creates==1,"missing name");
        System.out.println("PASS 158 requested count, missing title, real user theme after tool-free stop, cancellation");
    }
    void trustedEmpty()throws Exception{
        reset();
        json(envelope(message(fn("exact","create_playlist","{\"name\":\"雨天\"}")),"tool_calls"));
        turn("新建一个名为《雨天》的空歌单");
        check("completed".equals(status)&&env.creates==1&&env.playlistWrites==0&&env.store().playlists().get(0).songs.isEmpty(),"explicit empty");
        check(tools.equals(List.of("create_playlist","get_playlist"))&&bodies.get(0).getJSONArray("tools").length()==1&&
            bodies.get(0).getJSONArray("tools").getJSONObject(0).getJSONObject("function").getString("name").equals("create_playlist"),"create not advertised");
        reset();json(envelope(message(fn("wrong","create_playlist","{\"name\":\"被替换\"}")),"tool_calls"));
        turn("创建歌单《春日》");check(env.creates==1&&!"completed".equals(status),"provider changed title");
        reset();noCall();turn("新建一个叫清晨的歌单");check(env.creates==1&&form!=null&&!form.multiple,"provider prose created list");
        choose(0);check(env.creates==2&&env.store().playlists().get(0).name.equals("清晨"),"named continuation");
        System.out.println("PASS 158 named/empty exact native schema, refused substitution, no create from text until consent");
    }
    void failure()throws Exception{
        reset();env.ignoreCreation=true;search("R&B");turn(CHIP);choose(0);
        check("unverified".equals(status)&&env.creates==1&&env.playlistWrites==0&&env.agentPlaylists().isEmpty(),"trusted unpersisted returned list");
        turn("继续上次任务");check(!"completed".equals(status)&&env.creates==1&&env.playlistWrites==0,"uncertain create retried");
        env.ignoreCreation=false;env.ignoreAdd=true;reset();search("R&B");turn(CHIP);choose(0);
        check("partial".equals(status)&&env.creates==2&&env.playlistWrites==1&&env.agentPlaylists().get(0).songs.isEmpty()
             &&answer.contains("创建歌单：已核验")&&!answer.contains("新增 1 首"),"false success on empty playlist");
        turn("继续上次任务");check(!"completed".equals(status)&&env.creates==2&&env.playlistWrites==1,"unverified add retried");
        System.out.println("PASS 158 create acknowledgement is not persistence; lost add is partial; resume never duplicates uncertain write");
    }
    void changedFinalRead()throws Exception{
        env.badRead=true;reset();search("夜晚 R&B");turn(CHIP);choose(2,0);
        check("partial".equals(status)&&env.creates==1&&env.playlistWrites==1
               &&!receipts.get(3).optBoolean("success")&&answer.contains("回读歌曲或次序"),"same-count later reorder was acknowledged");
        check(env.store().playlists().get(0).songs.get(0).sourceId.equals("X"),"later order was overwritten");
        System.out.println("PASS 158 final read rejects same-count reorder after add without undoing manual edits");
    }
    void stale()throws Exception{
        reset();search("R&B");turn(CHIP);var before=form;
        reset();search("爵士");turn("给我新建个下班爵士歌单");
        runtime.choose(before,new int[]{0},this).get(10,TimeUnit.SECONDS);
        check(env.creates==0&&runtime.ownsChoice(form),"stale choice");
        env.lateCollision=true;choose(0);
        check(!"completed".equals(status)&&"partial".equals(status)&&env.creates==1&&env.playlistWrites==0
                &&env.agentPlaylists().get(0).name.equals("其他标题"),"concurrent rename overwritten");
        System.out.println("PASS 158 previous picker and concurrent rename cannot redirect or overwrite later list");
    }
    void noCandidate()throws Exception{
        env.discoveries.clear();reset();search("夜晚 R&B");turn(CHIP);
        check(form==null&&env.searchCalls==1&&env.recommendations==1&&"r&b".equals(env.style)&&env.creates==0&&!"completed".equals(status),"empty search");
        env.discoveries.add(FakeMusicEnv.song("X"));env.discoveries.add(FakeMusicEnv.song("X"));reset();search("爵士");turn("帮我建个两首爵士歌单");
        check(form==null&&!"completed".equals(status)&&env.creates==0&&answer.contains("不足 2 首"),"duplicate results inflate count");
        System.out.println("PASS 158 bounded empty search and deduplication: zero empty lists");
    }
    void protocol()throws Exception{
        reset();json(envelope(message(fn("search","search_music_catalog","{\"query\":\"夜晚 R&B\"}"),
             fn("wrongScope","create_playlist","{\"name\":\"夜晚 R&B\"}"),
             fn("badAdd","add_songs_to_playlist","{\"playlist\":\"收藏\",\"song_refs\":[\"song_1\"]}")),"tool_calls"));
        turn(CHIP);
        check(form!=null&&env.creates==0&&env.playlistWrites==0&&receipts.get(1).getString("code").equals("tool_not_offered")
                &&receipts.get(2).getString("code").equals("tool_not_offered"),"same-batch tool escalation");
        choose((int[])null);
        reset();search("夜晚 完全无关曲风");turn(CHIP);
        check(form!=null&&env.query.equals("夜晚 R&B")&&env.searchCalls==2&&env.creates==0,"wrong query relayed");
        choose((int[])null);
        config.selected=new AgentConfigStore.Provider(true,"https://api.deepseek.com","deepseek-flash","mock-key");
        reset();sse(event(message(fn("cut","search_music_catalog","{\"query\":\"夜晚 R&B\"}").put("index",0)),"tool_calls"));
        turn(CHIP);check(form==null&&tools.isEmpty()&&env.creates==0&&!"completed".equals(status),"incomplete frame reached registry");
        reset();sse(event(message(fn("ok","get_personalized_recommendations","{\"mode\":\"private\",\"style\":\"R&B\"}").put("index",0)),"tool_calls")+DONE);
        turn(CHIP);check(form!=null&&env.creates==0&&env.recommendations==1,"SSE candidate tool");
        choose(0);check("completed".equals(status)&&env.creates==1&&env.playlistWrites==1,"SSE approval");
        System.out.println("PASS 158 incomplete stream, injected hidden tools, wrong query, compliant DeepSeek SSE recommendation + approval");
    }
    void noPermission()throws Exception{
        for(String goal:List.of("怎么创建一个夜晚 R&B 歌单？","不要创建一个夜晚 R&B 歌单","我没有让你创建一个爵士歌单",
                "你创建一个夜晚 R&B 歌单了吗？","帮我看看有哪些歌单","“创建一个夜晚 R&B 歌单”是什么意思",
                "创建歌单的方法","创建歌单之前需要哪些准备","只解释‘创建一个夜晚 R&B 歌单’","例如，创建一个夜晚 R&B 歌单","请别新建歌单《新歌》","能不能创建一个夜晚 R&B 歌单？")){
            reset();for(int i=0;i<5;i++)noCall();
            AgentTask t=new AgentTask(goal);
            check(!t.needsPlanner()&&!t.definitions(registry.openAiDefinitions()).toString().contains("create_playlist"),"unauthorized schema "+goal);
            turn(goal);check(form==null&&env.creates==0&&env.playlistWrites==0&&!tools.contains("create_playlist"),"read only "+goal);
        }
        System.out.println("PASS 158 readonly, negated, quoted, hypothetical and explanatory goals cannot initiate creation");
    }
    void local()throws Exception{
        config.selected=new AgentConfigStore.Provider(false,"https://apihub.agnes-ai.com/v1","agnes-3.0-flash","");
        reset();turn("创建一个夜空歌单，不要播放");check(form!=null&&env.creates==0&&env.query.equals("夜空"),"a theme ending in 空 was treated as empty");choose((int[])null);
        reset();turn(CHIP);check(form!=null&&AgentRuntime.nativeQueueChoice(CHIP)&&env.creates==0,"local picker");
        choose(3);check("completed".equals(status)&&bodies.isEmpty()&&env.creates==1&&env.playlistWrites==1,"local write");
        System.out.println("PASS 158 key-free local route with the same selected rows and receipts");
    }
    static final String NAME="夜晚 R&B";
    ImportedPlaylist seed(String id,String... ids){
        return env.store().savePlaylist(new ImportedPlaylist(id,NAME,"local",
                Arrays.stream(ids).map(FakeMusicEnv::song).toList(),3456L)).get(0);
    }
    ImportedPlaylist fetch(String id){
        return env.agentPlaylists().stream().filter(p->p.id.equals(id)).findFirst().orElseThrow();
    }
    void mixed()throws Exception{
        seed("mine","A","X","B");
        reset();search("R&B");turn(CHIP);choose(2,0,1);
        check("completed".equals(status)&&env.creates==0&&env.playlistWrites==1&&keys(fetch("mine")).equals(List.of("Z","Y","A","X","B")),
                "did not preserve original order/missing-only prefix");
        check(receipts.get(2).optInt("added_count")==2&&receipts.get(2).optInt("already_present_count")==1&&answer.contains("新增 2 首"),
                "reported all rather than newly inserted");
        List<Song> big=new ArrayList<>();
        for(int i=0;i<141;i++)big.add(FakeMusicEnv.song("song"+i));
        big.add(FakeMusicEnv.song("Y"));
        env.store().savePlaylist(new ImportedPlaylist("mine",NAME,"local",big,3456L));
        reset();search("R&B");turn(CHIP);choose(1,2);
        check("completed".equals(status)&&env.creates==0&&env.playlistWrites==2&&keys(fetch("mine")).size()==143
                &&"Z".equals(keys(fetch("mine")).get(0))&&"Y".equals(keys(fetch("mine")).get(142)),"truncated readback or duplicate beyond first page");
        check(!receipts.get(1).has("tracks")&&receipts.get(3).getString("order_digest").length()==64,"not using bounded ordered proof");
        System.out.println("PASS 159 mixed membership and >100-track readback: only missing IDs prepended in picked order, originals unchanged");
    }
    void ambiguous()throws Exception{
        seed("first","A");seed("second","B","C");
        reset();search("R&B");turn(CHIP);choose(2,1);
        check(form!=null&&!form.multiple&&form.labels.size()==2&&"waiting_confirmation".equals(status)
                &&env.playlistWrites==0&&env.creates==0,"silent ambiguous write");
        choose((int[])null);
        check("cancelled".equals(status)&&env.playlistWrites==0,"ambiguous cancellation wrote");
        reset();search("R&B");turn(CHIP);choose(2,1);
        var stale=form;
        int selected=form.labels.get(0).contains("1 首")?0:1;
        choose(selected);
        check("completed".equals(status)&&env.creates==0&&env.playlistWrites==1
                &&keys(fetch("first")).equals(List.of("Z","Y","A"))&&keys(fetch("second")).equals(List.of("B","C")),"wrong named target");
        runtime.choose(stale,new int[]{1-selected},this).get(10,TimeUnit.SECONDS);
        check("rejected".equals(status)&&env.playlistWrites==1,"replayed second panel");
        System.out.println("PASS 159 two live same-name IDs: choose after songs, cancel, inert double-tap and explicit non-first ID");
    }
    void scopes()throws Exception{
        seed("target","A");
        for(String goal:List.of("只新建一个夜晚 R&B 歌单","另创建一个夜晚 R&B 歌单",
                "创建一个夜晚 R&B 歌单，不要复用已有歌单")){
            reset();search("R&B");turn(goal);
            if(form!=null)choose(0);
            check(!"completed".equals(status)&&env.creates==0&&env.playlistWrites==0&&keys(fetch("target")).equals(List.of("A")),
                    "new-only intent silently widened");
        }
        reset();json(envelope(message(fn("empty","create_playlist","{\"name\":\"夜晚 R&B\"}")),"tool_calls"));
        turn("新建一个名为《夜晚 R&B》的空歌单");
        check(!"completed".equals(status)&&env.creates==0&&env.playlistWrites==0&&keys(fetch("target")).equals(List.of("A")),"empty intent widened");
        env.store().savePlaylist(new ImportedPlaylist("target",NAME,"qq",List.of(FakeMusicEnv.song("A")),456L));
        reset();search("R&B");turn(CHIP);if(form!=null)choose(0);
        check(!"completed".equals(status)&&env.creates==0&&env.playlistWrites==0&&keys(fetch("target")).equals(List.of("A")),"wrote imported playlist");
        System.out.println("PASS 159 explicit new-only, empty and imported-only lists never inherit implicit write authority");
    }
    void races()throws Exception{
        seed("old","A");
        reset();search("R&B");turn(CHIP);
        env.store().removePlaylist("old");seed("new","B");choose(0);
        check(form!=null&&!form.multiple&&env.playlistWrites==0&&env.creates==0,"adopted silent replacement");
        env.store().removePlaylist("new");choose(0);
        check(!"completed".equals(status)&&env.creates==0&&env.playlistWrites==0&&env.agentPlaylists().isEmpty(),"created on disappearance");
        seed("local","A");reset();search("R&B");turn(CHIP);
        env.onEdit=()->env.store().renamePlaylist("local","手动修改");choose(0);
        check(!"completed".equals(status)&&env.playlistWrites==0&&"手动修改".equals(fetch("local").name),"missed rename in main-thread commit");
        seed("local","A");reset();search("R&B");turn(CHIP);
        env.onEdit=()->seed("local","A","B");choose(0);
        check(!"completed".equals(status)&&env.playlistWrites==0&&keys(fetch("local")).equals(List.of("A","B")),"overrode changed membership");
        System.out.println("PASS 159 stale panel, deletion, replacement and commit-time rename/membership edits remain inert");
    }
    void lostAck()throws Exception{
        seed("mine","A");env.loseAck=true;
        reset();search("R&B");turn(CHIP);choose(0,2);
        check("completed".equals(status)&&env.playlistWrites==1&&env.creates==0&&keys(fetch("mine")).equals(List.of("X","Z","A"))
                &&tools.equals(List.of(AgentTask.LOOKUP,"get_playlist","add_songs_to_playlist","get_playlist")),
                "lost acknowledgment must trigger one read and never a second write");
        var saved=new AgentLocalState(context).object("task");
        var events=saved.getJSONArray("receipts");
        check(!receipts.get(2).optBoolean("verified")&&receipts.get(3).optBoolean("reconciled")&&events.length()==4
                &&!events.getJSONObject(3).optBoolean("write",true)&&saved.getJSONObject("in_flight").length()==0
                &&answer.contains("回读")&&!answer.contains("未确认完成"),"contradictory recovery trail");
        var id=saved.getString("id");
        env.swapGeneration=true;
        reset();search("R&B");turn(CHIP);choose(1);
        check(!"completed".equals(status)&&env.playlistWrites==2&&env.creates==0&&tools.size()==4
                &&!receipts.get(3).optBoolean("verified")&&!id.equals(new AgentLocalState(context).object("task").getString("id")),
                "same name/count/order on another generation cannot prove the write");
        resumeFresh();
        check(!"completed".equals(status)&&env.playlistWrites==2,"failed reconciliation replayed a dispatched write");
        System.out.println("PASS 159 lost acknowledgment: one exact read completes; stale generation stays unverified even after restart, never rewritten");
    }
    void restore()throws Exception{
        seed("orig","A");env.badRead=true;reset();search("R&B");turn(CHIP);choose(2,0);
        check("partial".equals(status)&&env.playlistWrites==1&&env.creates==0,"bad final read not partial");
        String id=new AgentLocalState(context).object("task").getString("id");
        env.badRead=false;reset();resumeFresh();
        check(!"completed".equals(status)&&tools.equals(List.of("get_playlist"))&&env.playlistWrites==1&&bodies.isEmpty(),"restart trusted stale evidence");
        var list=fetch("orig");Collections.reverse(list.songs);env.store().setPlaylistSongOrder(list.id,list.songs);
        resumeFresh();
        check("completed".equals(status)&&env.playlistWrites==1&&env.creates==0&&tools.equals(List.of("get_playlist"))
                &&bodies.isEmpty()&&id.equals(new AgentLocalState(context).object("task").getString("id")),"read-only restart did not verify original task");
        System.out.println("PASS 159 restart after conflicting final read: same task + original ID only, no provider or replay, exact order required");
    }
    void favoriteAndTimer()throws Exception{
        env.favorites.add(env.queue.get(0));
        reset();turn("收藏播放队列第1首，然后设置30分钟后暂停。");
        check("completed".equals(status)&&tools.equals(List.of(AgentTask.QUEUE,AgentSelection.FAVORITES,AgentTask.TIMER))
                &&env.favoriteWrites==0&&env.timer==1_800_000L&&bodies.isEmpty(),"satisfied favorite should advance to timer");
        var prior=new AgentLocalState(context).object("task").getJSONArray("receipts");
        check("favorites".equals(prior.getJSONObject(1).getString("also_verified"))
                &&"goal_loop".equals(prior.getJSONObject(2).getString("route")),"no native read proof or loop route");
        System.out.println("PASS 159 non-playlist goal loop: real favorite read satisfies membership → timer verified, no extra favorite write");
    }
    interface Scenario {void run(PlaylistCreation158 t)throws Exception;}
    public static void main(String[] args)throws Exception{
        fakeHttps();
        for(Scenario test:List.<Scenario>of(PlaylistCreation158::exact,PlaylistCreation158::alternate,PlaylistCreation158::trustedEmpty,
                PlaylistCreation158::failure,PlaylistCreation158::changedFinalRead,PlaylistCreation158::stale,PlaylistCreation158::noCandidate,PlaylistCreation158::protocol,
                PlaylistCreation158::noPermission,PlaylistCreation158::local,PlaylistCreation158::mixed,
                PlaylistCreation158::ambiguous,PlaylistCreation158::scopes,PlaylistCreation158::races,PlaylistCreation158::lostAck,PlaylistCreation158::restore,PlaylistCreation158::favoriteAndTimer)){
            PlaylistCreation158 t=new PlaylistCreation158();
            Song playing=t.env.playing;List<Song> original=new ArrayList<>(t.env.queue);
            try {
                test.run(t);
                t.check(t.env.playbackChanges==0&&t.env.writes==0&&t.env.queue.equals(original)&&playing==t.env.playing,"queue or active playback changed");
            }finally{t.runtime.shutdown();}
        }
    }
}
