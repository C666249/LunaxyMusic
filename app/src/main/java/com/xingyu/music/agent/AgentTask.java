package com.xingyu.music.agent;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.xingyu.music.agent.AgentEvidence.any;

/** The model may order the requested tasks and choose an implementation.
 * Neither chat history nor the planner grants capabilities or supplies receipts. */
final class AgentTask {
    static final String MEMORY="search_music_memory", TASTE="get_taste_memory", QUEUE="get_play_queue";
    static final String PROFILE="get_taste_profile", RECENT="get_recent_listens", REC="get_personalized_recommendations";
    static final String LOOKUP="search_music_catalog", UNDO="undo_last_music_action", TIMER="set_sleep_timer";
    static final String READ_PREF="读取长期偏好", RECALL="检索音乐记忆", HISTORY="读取播放记录",
            ANALYZE="分析听歌行为", DISCOVER="推荐候选歌曲", QUEUE_VIEW="核对播放队列",
            LOOKUP_TRACK="搜索歌曲", LIST_VIEW="查询歌单", CURRENT="读取播放状态", ACTIVITY="查询操作历史",
            NETWORK="检索网页", OPEN="打开网页";
    private static final String[] PLAYLIST_WRITES={"create_playlist","rename_playlist","delete_playlist",
            "add_songs_to_playlist","remove_songs_from_playlist","reorder_playlist"};
    final String goal;
    final boolean queuePositionCheck;
    final AgentSelection selection;
    final AgentPlaylistDraft draft;
    final AgentRecommendation recommendation;
    AgentSelection.Display displayed;
    String profileSummary;
    int currentIndex=-1;
    final JSONObject state;
    final Set<String> required=new LinkedHashSet<>(), verified=new LinkedHashSet<>();
    final List<String> receipts=new ArrayList<>();
    private final Set<String> allowed=new LinkedHashSet<>();
    private final JSONObject steps=new JSONObject(), edges=new JSONObject();
    private final JSONArray events=new JSONArray();
    private final Set<String> availableRefs=new LinkedHashSet<>(), candidates=new LinkedHashSet<>();
    private final Set<String> knownQueue=new LinkedHashSet<>();
    private final java.util.LinkedHashMap<String,JSONObject> discovered=new java.util.LinkedHashMap<>();
    // Only homogeneous, read-only discovery can replace a free-form summary.
    // Aggregate all verified seeds in order, not just the last tool response.
    boolean catalogAnswer(){
        if(selection!=null||draft!=null||recommendation!=null||!required.contains(DISCOVER))return false;
        for(String key:required)if(!HISTORY.equals(key)&&!ANALYZE.equals(key)&&!DISCOVER.equals(key))return false;
        return true;
    }
    private void collectResults(JSONArray rows)throws Exception{
        int cap=desiredCount>0?Math.min(20,desiredCount):20;
        for(int i=0;i<rows.length()&&discovered.size()<cap;i++){
            JSONObject row=rows.optJSONObject(i);
            if(row==null||row.optString("key").isEmpty()||row.optString("song_ref").isEmpty()
                    ||row.optString("title").trim().isEmpty())continue;
            discovered.putIfAbsent(row.getString("key"),new JSONObject(row.toString()));
        }
        if(!discovered.isEmpty())displayed=new AgentSelection.Display(AgentSelection.Source.RESULTS,new JSONArray(discovered.values()));
    }
    boolean awaiting, rejected, failed, resumed;
    private boolean hasExplicitFollowUp;
    private String sourceRef;
    private final int desiredCount;
    private final int requestedMinutes;

    AgentTask(String input) throws Exception {this(input,null,false);}
    AgentTask(String input,AgentSelection.Display previous,boolean reconcileFavorites) throws Exception {
        this(input,previous,reconcileFavorites,null,null);
    }
    AgentTask(String input,AgentPlaylistDraft proposed)throws Exception{
        this(input,null,false,proposed,null);
    }
    static AgentTask bound(String input,AgentSelection pick)throws Exception{
        return new AgentTask(input,null,false,null,pick);
    }
    private AgentTask(String input,AgentSelection.Display previous,boolean reconcileFavorites,AgentPlaylistDraft proposed,
                      AgentSelection bound)throws Exception{
        queuePositionCheck=proposed==null&&!reconcileFavorites&&AgentQueuePlacement.asksPosition(input);
        AgentResultPlaylist reference=proposed!=null||bound!=null||queuePositionCheck||reconcileFavorites?null:AgentResultPlaylist.parse(input);
        AgentPlaylistDraft parsed=reference!=null?AgentPlaylistDraft.fromResults(reference,previous):
                proposed!=null?proposed:queuePositionCheck||reconcileFavorites?null:AgentPlaylistDraft.parse(input);
        // A grounded composite carries a style, explicit picker and independent
        // timer. Do not drop any of those slots by routing it as an ordinal.
        selection=bound!=null?bound:proposed!=null||queuePositionCheck||reference!=null||parsed!=null&&parsed.timed()?null:
                reconcileFavorites?AgentSelection.reconcileFavorites():AgentSelection.parse(input,previous);
        this.goal=input;
        draft=selection==null?parsed:null;
        recommendation=selection==null&&draft==null?AgentRecommendation.parse(input):null;
        this.desiredCount=number(input,"([0-9]{1,3}|[一二三四五六七八九十两])\\s*首(?:类似|相似|推荐|新歌|没听过|未听过)");
        this.requestedMinutes=draft!=null&&draft.timed()?draft.timerMinutes:minutes(java.text.Normalizer.normalize(input,java.text.Normalizer.Form.NFKC)
                .replaceAll("[《「“][^》」”]*[》」”]",""));
        state=new JSONObject().put("id",UUID.randomUUID().toString()).put("goal",input)
                .put("phase","running").put("steps",steps).put("dependencies",edges)
                .put("receipts",events).put("calls",0).put("in_flight",new JSONObject());
        if(draft!=null){
            if(draft.name.isEmpty()&&!draft.unnamed()){awaiting=true;need("确认歌单名");}
            else {
                if(draft.themed&&!draft.fromResults()){
                    need(LOOKUP_TRACK);enable(REC);
                    if(draft.discovery==null)enable(LOOKUP);
                }
                need(draft.targetStep(),LOOKUP_TRACK);
                enable(AgentPlaylistDraft.GET);
                if(AgentPlaylistDraft.CREATE.equals(draft.targetStep()))enable(AgentPlaylistDraft.CREATE);
                if(draft.themed){
                    need(AgentPlaylistDraft.ADD,draft.targetStep());
                    enable(AgentPlaylistDraft.ADD);
                }
                need(AgentPlaylistDraft.CHECK,draft.targetStep(),AgentPlaylistDraft.ADD);
                if(draft.timed()){
                    need("timer",AgentPlaylistDraft.CHECK);
                    enable(TIMER);
                }
            }
        }else if(recommendation!=null){
            need(DISCOVER);
            if(recommendation.inRange())enable(REC);
            else awaiting=true;
        }else if(queuePositionCheck){need(QUEUE_VIEW);enable(QUEUE);}
        else if(selection==null)derive(AgentEvidence.intentText(input));
        else if(selection.op==AgentSelection.Operation.ASK){awaiting=true;need("确认歌曲");}
        else {
            if(selection.byTitle)enable(LOOKUP);
            if(selection.freshRecommendations){need(DISCOVER);enable(REC);}
            if(selection.source==AgentSelection.Source.QUEUE||selection.source==AgentSelection.Source.CURRENT||selection.op==AgentSelection.Operation.PLACE){
                need(QUEUE_VIEW);enable(QUEUE);
            }
            if(selection.op==AgentSelection.Operation.CHECK||selection.op==AgentSelection.Operation.SAVE){need(AgentSelection.CHECK);enable(AgentSelection.FAVORITES);}
            if(selection.op==AgentSelection.Operation.SAVE||selection.op==AgentSelection.Operation.PLAY||selection.routing()){
                need(selection.writeStep(),QUEUE_VIEW,AgentSelection.CHECK);
                enable(selection.writeTool());
                if(selection.withTimer){need("timer",selection.writeStep());enable(TIMER);}
            }
        }
        state.put("resumable",hasWrites() || required.size()>2);
    }
    private static int number(String s,String pattern) {
        Matcher m=Pattern.compile(pattern).matcher(s);
        if(!m.find())return -1;
        String n=m.group(1);
        if("两".equals(n))return 2;
        if(n.matches("[0-9]+"))return Integer.parseInt(n);
        return "零一二三四五六七八九十".indexOf(n);
    }
    private static final Pattern DURATION=Pattern.compile(
            "(?<![0-9零〇一二三四五六七八九十百千两])([0-9]{1,3}|[零〇一二两三四五六七八九十百]{1,6})\\s*(个半小时|个?小时|分钟)");
    static int minutes(String s){
        if(any(s,"取消定时","取消睡眠","取消原定时","关闭定时器"))return 0;
        Matcher duration=DURATION.matcher(s);
        int h=-1,m=-1;
        while(duration.find()){
            int value;
            try{value=AgentQueuePlacement.ordinal(duration.group(1));}
            catch(IllegalArgumentException invalid){return -1;}
            if("分钟".equals(duration.group(2))){
                if(m!=-1)return -1; // multiple independent times require clarification
                m=value;
            }else{
                if(h!=-1||m!=-1)return -1;
                h=value;
                if("个半小时".equals(duration.group(2)))m=30;
            }
        }
        if(h<0&&m<0&&any(s,"半小时","半个小时"))return 30;
        return h<0?m:h*60+Math.max(0,m);
    }
    private void enable(String... names){allowed.addAll(Arrays.asList(names));}
    private void need(String key,String... dependencies)throws Exception{
        if(!required.add(key))return;
        steps.put(key,new JSONObject().put("state","pending"));
        JSONArray deps=new JSONArray();
        // A shared prerequisite (e.g. create before add) is not its own prerequisite.
        for(String dep:dependencies)if(!key.equals(dep)&&required.contains(dep))deps.put(dep);
        edges.put(key,deps);
    }
    static boolean upcomingQuestion(String text){
        String q=java.text.Normalizer.normalize(text,java.text.Normalizer.Form.NFKC).replaceAll("\\s+","");
        return q.matches("(?:请|麻烦)?(?:帮我)?(?:看看|看下|看一下|查查|查一下)?(?:后头|后面|接下来|待会儿?)"
                +"(?:还)?(?:会|要|将)?(?:排了|排着|有|播|放|播放)(?:些)?(?:啥|什么|哪些|哪几首)(?:歌|曲子)?[呢啊]?[?。!]?");
    }
    static boolean currentQuestion(String text){
        String q=java.text.Normalizer.normalize(text,java.text.Normalizer.Form.NFKC).replaceAll("\\s+","");
        return q.matches("(?:请问|请|麻烦|帮我)?(?:耳机里|音响里)?(?:这会儿?|此刻|现在|这时候|正在)"
                +"(?:正?在)?(?:播放|唱|放|听|响)(?:着)?(?:的)?(?:是)?(?:什么歌|啥歌|啥|哪一?首歌?|哪一?曲|什么歌名)[呢呀啊]?[?。!]?");
    }
    private void derive(String text)throws Exception {
        Set<String> writes=AgentEvidence.required(text);
        hasExplicitFollowUp=any(text,"上一条","刚才","那几首","这几首","上面几首","刚推荐","上面那","它们","这首","那首","上面第","上一首推荐");
        if(AgentEvidence.blocked(text)||any(text,"不要读取","别读取","不要查询","不要调用工具"))return;
        if(AgentPlaylistDraft.unresolvedChoice(goal)){
            awaiting=true;need("确认选曲要求");
            state.put("reason","我还没能把选歌范围和后续操作对应起来。请说明从哪组选歌、选完要做什么。没有改动歌单或定时。");
            return;
        }
        boolean recall=AgentEvidence.memoryQuery(text);
        boolean memoryWrite=writes.contains("taste");
        boolean related=any(text,"相似","类似","推荐","私人雷达","每日发现","找新歌","首新歌","没听过");
        boolean behavior=any(text,"常听","历史播放","最近听","最近播","近期听","近期播","播放记录","听歌记录","听过的歌","最近最爱");
        boolean infer=any(text,"分析","画像","推测","猜猜","口味分析") && any(text,"常听","音乐","歌手","习惯","听歌","口味","风格","偏好");
        boolean undo=any(text,"撤销","回退")&&writes.contains("queue");
        if(recall||memoryWrite){
            enable(TASTE,MEMORY);
            if(recall) {need(READ_PREF);need(RECALL);}
            if(memoryWrite) {
                need("taste");
                for(String name:new String[]{"remember_music_preference","forget_music_memory","update_taste_preference"})
                    if(AgentEvidence.permits(name,"",text))enable(name);
            }
            if(!any(text,"然后","再帮我","并播放","并加入","并设置","同时","之后再","分析","并推荐","根据我","按我","依照")&&writes.size()<=1)return;
        }
        if(undo){need("queue");enable(UNDO,"get_recent_actions");return;}
        if(behavior){need(HISTORY); enable(RECENT);}
        if(infer){need(ANALYZE,HISTORY); enable(PROFILE,RECENT);}
        if(related){
            need(DISCOVER,HISTORY,ANALYZE);
            enable(REC,"find_similar_songs",LOOKUP,TASTE,MEMORY,PROFILE,RECENT);
        }
        if(any(text,"历史操作","最近操作","操作历史","操作记录","上次操作","最近的操作")){
            need(ACTIVITY);enable("get_recent_actions");
        }
        if(upcomingQuestion(text)||writes.contains("queue") || any(text,"播放队列","待播队列","接下来的歌","播放列表","待播位置","队列里")
                ||writes.contains("playlist")&&text.contains("队列")){
            need(QUEUE_VIEW);enable(QUEUE);
            if(writes.contains("queue")){
                need("queue",QUEUE_VIEW,DISCOVER,HISTORY,ANALYZE);
                enable(LOOKUP,"search_by_lyric","get_playlist","list_playlists");
                if(AgentEvidence.permits("add_to_queue","",text))enable("add_to_queue");
                if(AgentEvidence.permits("edit_play_queue","move",text)||AgentEvidence.permits("edit_play_queue","remove",text))enable("edit_play_queue");
            }
        }
        if(writes.contains("playlist")||text.contains("歌单")){
            enable("list_playlists","get_playlist","audit_playlist");
            if(writes.contains("playlist")){
                enable(LOOKUP);
                // Unresolved creation must never fall through to an existing
                // list or give the provider authority to invent a new name.
                boolean unbound=any(text,"新建","创建","建立");
                if(unbound)state.put("reason","请单独说明要新建的歌单名或主题，不会改动已有歌单。");
                for(String t:PLAYLIST_WRITES)if(!unbound&&AgentEvidence.permits(t,"",text)){
                    enable(t);need(t,"create_playlist",DISCOVER);
                }
                if(!required.stream().anyMatch(k->Arrays.asList(PLAYLIST_WRITES).contains(k)))need("playlist");
            }else if(!writes.contains("play"))need(LIST_VIEW);
        }
        if(writes.contains("play")){
            need("play",DISCOVER);enable(LOOKUP,"play_music","get_now_playing");
            if(text.contains("歌单"))enable("play_playlist","get_playlist","list_playlists");
            if(text.contains("队列"))enable("edit_play_queue",QUEUE);
        }
        if(writes.contains("control")){need("control");enable("playback_control","get_now_playing");}
        if(writes.contains("timer")){need("timer");enable(TIMER);}
        if(writes.contains("mode")){need("mode");enable("set_listening_mode");}
        if(((required.isEmpty()&&currentQuestion(text))||any(text.replace("播放列表","").replace("播放队列",""),"在播放","在放","现在听","播放状态","播到哪","正在听","当前歌曲","当前曲目","现在放","现在播"))&&!writes.contains("play")){
            need(CURRENT);enable("get_now_playing");
        }
        if(any(text,"联网","网上","网页","榜单","新闻","网站","链接","浏览器")){
            enable("web_search");
            if(any(text,"打开","浏览器里查")){need(OPEN);enable("open_external_browser");}
            else need(NETWORK);
        }
        if(!related&&!hasWrites()&&!required.contains(NETWORK)&&!required.contains(OPEN)
                &&any(text,"搜","找歌","查歌","歌词","曲库","帮我找","帮我查","帮我看看有没有")){
            need(LOOKUP_TRACK);enable(LOOKUP,"search_by_lyric");
        }
        if(required.isEmpty()&&any(text,"音乐偏好","我的口味","我的音乐喜好","我的听歌","爱听什么")){
            enable(TASTE,MEMORY);need(READ_PREF);need(RECALL);
        }
    }
    static boolean writeStep(String k){
        return Arrays.asList("favorites","queue","control","play","timer","mode","taste","playlist",OPEN).contains(k)
                || Arrays.asList(PLAYLIST_WRITES).contains(k);
    }
    int requestedTimerMinutes(){return requestedMinutes;}
    boolean hasWrites(){for(String k:required)if(writeStep(k))return true;return false;}
    boolean recallOnly(){return required.size()==2&&required.contains(RECALL)&&required.contains(READ_PREF);}
    boolean fixedMemoryWrite(){return required.size()==1&&required.contains("taste")&&!any(goal,"默认曲风","避开歌手","清除偏好");}
    void markReadFailure(){failed=true;}
    boolean useHistory(){return required.isEmpty()||hasExplicitFollowUp&&!any(goal,"分析我最近","类似的新歌","我最近常听");}
    boolean complete(){return !required.isEmpty()&&events.length()>0&&verified.containsAll(required)&&!hasUncertain();}
    boolean hasUncertain(){return state.optJSONObject("in_flight").length()>0;}
    // The journal binds a *specific* in-flight edit, including the original
    // list generation and every recording. Unknown creation has no durable
    // destination ID; a new same-name object is never proof of that create.
    JSONObject pendingPlaylistEdit(){
        JSONObject open=state.optJSONObject("in_flight");
        if(draft==null||!draft.themed||draft.id().isEmpty()||!verified.contains(draft.targetStep())
                ||verified.contains(AgentPlaylistDraft.ADD)||open==null||open.length()!=1)return null;
        JSONObject action=open.optJSONObject(AgentPlaylistDraft.ADD);
        if(action==null||!AgentPlaylistDraft.ADD.equals(action.optString("name")))return null;
        JSONObject proof=action.optJSONObject("expected");
        if(proof==null||!"playlist".equals(proof.optString("kind"))||!draft.id().equals(proof.optString("playlist_id"))
                ||proof.optString("target").length()!=64||proof.optString("target").equals(proof.optString("before")))return null;
        return proof;
    }
    AgentGoalLoop.Call readback()throws Exception{
        return pendingPlaylistEdit()==null?null:new AgentGoalLoop.Call(AgentPlaylistDraft.GET,
                new JSONObject().put("playlist",draft.id()));
    }
    boolean needsPlanner(){if(draft!=null)return false;return required.size()>=3||hasWrites()&&required.size()>=2 && !required.contains(QUEUE_VIEW);}
    String stepFor(String name,JSONObject args){
        if(recommendation!=null&&LOOKUP.equals(name))return DISCOVER;
        if(draft!=null){
            if(REC.equals(name))return LOOKUP_TRACK;
            if(AgentPlaylistDraft.GET.equals(name)&&pendingPlaylistEdit()!=null)return AgentPlaylistDraft.ADD;
            if(AgentPlaylistDraft.GET.equals(name))return draft.reused()&&!verified.contains(draft.targetStep())
                    ?draft.targetStep():AgentPlaylistDraft.CHECK;
        }
        return switch(name){
            case RECENT -> HISTORY;case PROFILE -> ANALYZE;case REC,"find_similar_songs" -> DISCOVER;
            case LOOKUP,"search_by_lyric" -> LOOKUP_TRACK;case MEMORY -> RECALL;case TASTE -> READ_PREF;
            case AgentSelection.FAVORITES -> AgentSelection.CHECK;case QUEUE -> QUEUE_VIEW;case "get_now_playing" -> CURRENT;
            case "get_playlist","list_playlists","audit_playlist" -> LIST_VIEW;
            case "get_recent_actions" -> ACTIVITY;case "web_search" -> NETWORK;case "open_external_browser" -> OPEN;
            default -> Arrays.asList(PLAYLIST_WRITES).contains(name)?name:AgentEvidence.category(name,args.optString("action"));
        };
    }
    boolean ready(String k){
        JSONArray deps=edges.optJSONArray(k);
        if(deps!=null)for(int i=0;i<deps.length();i++)if(!verified.contains(deps.optString(i)))return false;
        return true;
    }
    // A valid proposal narrows sequencing; it cannot add a tool or grant a
    // permission. Auxiliary reads (lookup, recheck) remain available. Skip
    // exhausted branches so an independent, ready goal can still run.
    String nextStep(){return nextStep(java.util.Collections.emptySet());}
    String nextStep(Set<String> stalled){
        JSONArray ordered=state.optJSONArray("proposal");
        if(ordered!=null)for(int i=0;i<ordered.length();i++){
            JSONObject item=ordered.optJSONObject(i);
            String key=item==null?"":item.optString("stage","");
            if(!stalled.contains(key)&&required.contains(key)&&!verified.contains(key)&&ready(key)
                    &&!state.optJSONObject("in_flight").has(key)&&!exhausted(key))return key;
        }
        for(String key:required)if(!stalled.contains(key)&&!verified.contains(key)&&ready(key)
                &&!state.optJSONObject("in_flight").has(key)&&!exhausted(key))return key;
        return "";
    }
    /** A model can stall after reading a fully specified source and destination.
     * This recovery is restricted to a complete, single ordinal instruction,
     * never a guessed title, a multi-target request or an earlier chat list. */
    boolean boundQueueMove(){
        if(selection!=null||required.size()!=2||!required.contains(QUEUE_VIEW)||!required.contains("queue")
                ||hasUncertain()||verified.contains("queue")||!allowed.contains("add_to_queue"))return false;
        String raw=java.text.Normalizer.normalize(goal,java.text.Normalizer.Form.NFKC).replaceAll("\\s+","");
        if(AgentQueuePlacement.sourceNumber(raw)<=0||!raw.matches(
                "^(?:把|将|从|请把|帮我把)(?:当前|我的)?(?:播放)?(?:队列|列表)(?:中的|里的|中|里|的)?第[0-9零〇一二两三四五六七八九十百]+(?:首|个|曲)(?:歌曲|歌)?"
                +"(?:加到|放到|加在|放在|插到|插在|排在|排到)(?:接下来(?:要播)?|待播|下|播放队列|队列)?(?:的)?第[0-9零〇一二两三四五六七八九十百]+(?:首|个(?:位置)?|位(?:置)?|曲)[。!]?$"))return false;
        try{
            AgentQueuePlacement.Kind kind=AgentQueuePlacement.interpret(raw,java.util.Collections.emptyList()).kind;
            return kind==AgentQueuePlacement.Kind.UPCOMING||kind==AgentQueuePlacement.Kind.FINAL;
        }catch(IllegalArgumentException invalid){return false;}
    }
    JSONObject boundQueueArgs()throws Exception{
        if(!boundQueueMove()||!verified.contains(QUEUE_VIEW)||sourceRef==null||sourceRef.isEmpty()
                ||!knownQueue.contains(sourceRef)||!permitted("add_to_queue",new JSONObject()))return null;
        return new JSONObject().put("song_refs",new JSONArray().put(sourceRef));
    }
    private boolean exhausted(String key){
        JSONObject step=steps.optJSONObject(key);
        return step!=null&&step.optInt("attempts",0)>=3;
    }
    private boolean inPlan(String key){
        if(exhausted(key))return false;
        if(!state.has("proposal")||!writeStep(key))return true;
        return nextStep().equals(key);
    }
    boolean permitted(String name,JSONObject args){
        if(!allowed.contains(name))return false;
        String k=stepFor(name,args);
        if(!ready(k)||!inPlan(k))return false;
        if(!AgentToolRegistry.isMutation(name,args))return true;
        if(!required.contains(k)||verified.contains(k)||state.optJSONObject("in_flight").has(k))return false;
        if(draft!=null){
            if(TIMER.equals(name))return draft.timed()&&verified.contains(AgentPlaylistDraft.CHECK)&&state.has("draft_proof");
            return !draft.themed||draft.approved();
        }
        if(selection!=null)return TIMER.equals(name)?selection.withTimer:selection.accepts(name,args);
        if(!AgentEvidence.permits(name,args.optString("action",""),goal))return false;
        return true;
    }
    String checkTarget(String name,JSONObject args) {
        if(name.equals(TIMER)){
            if(!(args.opt("minutes") instanceof Number amount)||amount.doubleValue()!=requestedMinutes)
                return "定时参数与本轮请求不一致";
            if(requestedMinutes<0||requestedMinutes>720||requestedMinutes==0&&!any(goal,"取消定时","取消睡眠","取消原定时","关闭定时器")
                    ||args.optInt("minutes",-1)!=requestedMinutes)
                return "请核对定时分钟数，不能扩大或替换原指令";
        }
        if(draft!=null)return draft.validate(name,args);
        if(recommendation!=null)return recommendation.validate(name,args);
        if(name.equals("set_listening_mode") && !("immersive".equals(args.optString("mode"))==goal.contains("沉浸")))return "听歌模式与目标不一致";
        if(selection==null&&(name.equals("add_songs_to_playlist")||name.equals("remove_songs_from_playlist")||name.equals("reorder_playlist"))){
            JSONArray refs=args.optJSONArray(name.equals("reorder_playlist")?"ordered_song_refs":"song_refs");
            if(refs!=null)for(int i=0;i<refs.length();i++){
                String ref=refs.optString(i,"");
                if(!availableRefs.contains(ref)&&!knownQueue.contains(ref))return "歌单编辑需要本轮真实的歌曲引用";
            }
            if(name.equals("add_songs_to_playlist")&&sourceRef!=null
                    &&(refs==null||refs.length()!=1||!sourceRef.equals(refs.optString(0))))
                return "歌曲与本轮指定的队列来源不一致";
        }
        if(name.equals("add_to_queue")){
            JSONArray refs=args.optJSONArray("song_refs");
            if(refs==null||refs.length()==0)return "没有已核对的歌曲引用";
            if(selection!=null)return selection.accepts(name,args)?"":"请重新核对选中的歌曲";
            if(sourceRef!=null&&(sourceRef.isEmpty()||refs.length()!=1||!sourceRef.equals(refs.optString(0))))
                return "歌曲与本轮指定的队列来源不一致";
            if(desiredCount>0&&refs.length()!=desiredCount)return "歌曲数量与目标不一致，需要 "+desiredCount+" 首";
            for(int i=0;i<refs.length();i++){
                String key=refs.optString(i,"");
                if(!hasExplicitFollowUp&&!availableRefs.contains(key)&&!knownQueue.contains(key))return "请先核对本轮歌曲来源";
                if(required.contains(DISCOVER)&&(!candidates.contains(key)||knownQueue.contains(key)))
                    return "请从本轮推荐的新歌中选择，勿重复队列歌曲";
            }
            String anchor=args.optString("after_song_ref","");
            if(!anchor.isEmpty()&&!knownQueue.contains(anchor))return "请重新核对队列锚点";
            // Native queue preflight independently binds positional arguments to this user goal
            // and the live queue. Do not force the model to calculate app indices itself.
        }
        if(name.equals("open_external_browser")&&!goal.contains(args.optString("target")))return "打开目标与原请求不一致";
        return "";
    }
    void bindUpcomingRead()throws Exception{
        need(QUEUE_VIEW);enable(QUEUE);
        state.put("semantic_read","upcoming_queue");
    }

    JSONArray definitions(JSONArray all)throws Exception{
        JSONArray out=new JSONArray();
        for(int i=0;i<all.length();i++){
            JSONObject item=all.getJSONObject(i);String name=item.getJSONObject("function").getString("name");
            if(!allowed.contains(name))continue;
            // The candidate picker, not a model call, grants a themed write.
            // Readback uses only the native ID, never a model-supplied selector.
            if(draft!=null&&(draft.themed? !LOOKUP.equals(name)&&!REC.equals(name):!AgentPlaylistDraft.CREATE.equals(name)))continue;
            String k=stepFor(name,new JSONObject());
            if(!inPlan(k))continue;
            if(writeStep(k)&&(!ready(k)||verified.contains(k)||state.optJSONObject("in_flight").has(k)))continue;
            if(DISCOVER.equals(k)&&!ready(k))continue;
            out.put(item);
        }
        return out;
    }
    /** No-tool turns may ask the model to parse human language, never to
     * authorize a write. The proposal must echo the actual object and amount
     * from this turn; all native references are resolved only after consent. */
    String interpretPrompt(){
        return "你是 Lunaxy 的意图解析器。仅解释本轮真实用户消息，绝不执行。普通聊天直接回答，不能声称已执行、正在操作或承诺稍后完成。"
                +"若询问自己的音乐喜好，返回 {\"kind\":\"intent\",\"action\":\"preferences\"}。"
                +"若要求将具体歌曲安排在当前曲目往后第 N 首，返回 {\"kind\":\"intent\",\"action\":\"queue_insert\",\"title\":\"原文歌名\",\"upcoming\":3}，数字来自原文。"
                +"意图 JSON 只返回单个对象，不给出歌曲 ID 或任何权限。拒绝、假设、查询或多项操作不能转换成这一写入。"
                +"不要调用工具。";
    }
    AgentTask interpretation(String content)throws Exception{
        if(!required.isEmpty()||content==null||content.length()>1600||!content.trim().startsWith("{"))return null;
        org.json.JSONTokener parser=new org.json.JSONTokener(content);
        Object parsed=parser.nextValue();
        if(parser.nextClean()!=0||!(parsed instanceof JSONObject proposal)||!"intent".equals(proposal.optString("kind")))return null;
        String raw=java.text.Normalizer.normalize(goal,java.text.Normalizer.Form.NFKC).replaceAll("\\s+","");
        String plain=AgentEvidence.intentText(raw);
        if(AgentEvidence.blocked(plain)||any(plain,"不","别","如果","只是","举例","取消","没让","禁止","拒绝","不要","暂时","假设","并且","随后","然后","同时","再设置","删除","移除"))return null;
        String action=proposal.optString("action","");
        String canonical;
        if("preferences".equals(action)&&proposal.length()==2){
            if(!plain.contains("我")||!any(plain,"歌曲","音乐","曲风","听","口味","喜好","风格","偏爱","偏好","喜欢"))return null;
            canonical="你记住了我哪些音乐偏好";
        }else if("queue_insert".equals(action)&&proposal.length()==4){
            if(any(plain,"为什么","如何","怎么","是否","吗","?","哪首","举例","能否","歌单","定时","收藏","改名","推荐","查找"))return null;
            if(!(proposal.opt("title") instanceof String title)||title.isEmpty()||title.length()>120||
                    title.matches("(?s).*[《》「」“”\\p{Cntrl}].*"))return null;
            String object=java.text.Normalizer.normalize(title,java.text.Normalizer.Form.NFKC).replaceAll("\\s+","");
            if(object.isEmpty()||!raw.contains(object))return null;
            Matcher names=Pattern.compile("[《「“]([^》」”]+)[》」”]").matcher(raw);
            if(names.find()&&(!names.group(1).equals(object)||names.find()))return null;
            if(!(proposal.opt("upcoming") instanceof Number n))return null;
            int offset=n.intValue();
            if(offset<1||offset>100||offset!=n.doubleValue())return null;
            String remaining=raw.replace(object,"").replaceAll("[《》「」“”]","");
            Matcher ordinal=Pattern.compile("第([0-9]{1,3}|[零〇一二两三四五六七八九十百]{1,6})(?:首|个|位|曲)").matcher(remaining);
            if(!ordinal.find()||AgentQueuePlacement.ordinal(ordinal.group(1))!=offset||ordinal.find())return null;
            canonical="把《"+object+"》排在待播第"+offset+"首";
        }else return null;
        AgentTask result=new AgentTask(canonical);
        result.state.put("id",state.getString("id")).put("choice_reply",goal).put("resumable",false);
        if("preferences".equals(action))return result.recallOnly()?result:null;
        if(result.selection==null||!result.selection.byTitle||result.required.size()!=2)return null;
        result.state.put("proposed",true);
        return result;
    }
    String planPrompt(){
        return "只根据本条用户目标规划，不执行。返回 JSON {\"steps\":[{\"stage\":\"候选目标\",\"tool\":\"候选工具名\",\"purpose\":\"具体目标\"}]}。"
                +"每个目标一次，按依赖排序。不虚构结果、授权或参数。候选目标："+required+"，依赖："+edges+"，候选工具："+allowed;
    }
    void propose(String raw)throws Exception{
        if(raw==null||raw.length()>8000)return;
        JSONArray proposed=new JSONObject(raw.trim().replaceFirst("^```(?:json)?\\s*(?=\\{)","").replaceFirst("\\s*\u0060\u0060\u0060$","")).getJSONArray("steps");
        if(proposed.length()>12)return;
        JSONArray accepted=new JSONArray();Set<String> seen=new LinkedHashSet<>();
        for(int i=0;i<proposed.length();i++){
            JSONObject p=proposed.getJSONObject(i);
            String k=p.getString("stage"),name=p.getString("tool"),purpose=p.getString("purpose").trim();
            if(!required.contains(k)||!allowed.contains(name)||!stepFor(name,new JSONObject()).equals(k)
                    ||purpose.isEmpty()||purpose.length()>100||!seen.add(k))return;
            JSONArray deps=edges.optJSONArray(k);
            for(int j=0;j<deps.length();j++)if(!seen.contains(deps.optString(j)))return;
            accepted.put(new JSONObject().put("stage",k).put("tool",name).put("purpose",purpose));
        }
        if(seen.containsAll(required))state.put("proposal",accepted);
    }
    String brief(){
        if(draft!=null)return draft.brief();
        Set<String> left=new LinkedHashSet<>(required);left.removeAll(verified);
        return "当前目标："+goal+"；下一可执行步骤："+nextStep()+"；已核验："+verified+"；待完成："+left+"；依赖："+edges+
                "；计划："+state.optString("proposal","按待完成目标逐一执行")+"。只执行本轮任务，已核验的写入或状态不明的步骤不可重复。";
    }
    void startWrite(String name,JSONObject args,JSONObject expected,AgentLocalState store)throws Exception{
        String k=stepFor(name,args);
        state.getJSONObject("in_flight").put(k,new JSONObject().put("name",name).put("args",args).put("expected",expected)
                .put("at",System.currentTimeMillis()));
        steps.getJSONObject(k).put("state","in_flight");
        state.put("phase","write_in_flight");
        store.checkpoint(state);
    }
    private void track(JSONArray values,Set<String> out){
        if(values!=null)for(int i=0;i<values.length();i++){
            JSONObject s=values.optJSONObject(i);if(s!=null&&s.has("song_ref"))out.add(s.optString("song_ref"));
        }
    }
    void record(String name, JSONObject args, JSONObject result, boolean blocked) throws Exception{
        String k=stepFor(name,args);
        boolean write=AgentToolRegistry.isMutation(name,args);
        String status=result.optString("status","");
        boolean notExecuted="not_executed".equals(status)||"waiting_confirmation".equals(status);
        boolean confirmed=!blocked&&!notExecuted&&result.optBoolean("success",false)
                &&result.optBoolean("verified",!write)&&!"unconfirmed".equals(status)&&!"failed".equals(status);
        boolean audit=!write&&AgentPlaylistDraft.ADD.equals(k)&&AgentPlaylistDraft.GET.equals(name)&&pendingPlaylistEdit()!=null;
        if(audit)confirmed&=result.optBoolean("reconciled")&&result.optBoolean("verified");
        if(confirmed&&!write){
            if(name.equals(QUEUE)){
                knownQueue.clear();
                if(selection==null&&sourceRef==null){
                    int source=AgentQueuePlacement.sourceNumber(goal);
                    if(source>0){
                        JSONObject row=result.getJSONArray("queue").optJSONObject(source-1);
                        sourceRef=row==null?"":row.optString("song_ref","");
                    }
                }
            }
            if(selection==null&&!hasWrites()&&required.contains(k)){
                if(name.equals(QUEUE)){
                    displayed=new AgentSelection.Display(AgentSelection.Source.QUEUE,result.getJSONArray("queue"));
                    currentIndex=result.getJSONObject("playback").optInt("queue_index",-1);
                }else if(catalogAnswer()&&DISCOVER.equals(k)&&result.optJSONArray("tracks")!=null)
                    collectResults(result.getJSONArray("tracks"));
                else if((DISCOVER.equals(k)||LOOKUP_TRACK.equals(k))&&result.has("tracks"))
                    displayed=new AgentSelection.Display(AgentSelection.Source.RESULTS,result.getJSONArray("tracks"));
            }
            track(result.optJSONArray("queue"),knownQueue);
            track(result.optJSONArray("tracks"),availableRefs);
            if(DISCOVER.equals(k))track(result.optJSONArray("tracks"),candidates);
            if(catalogAnswer()&&DISCOVER.equals(k)&&discovered.size()<Math.max(1,desiredCount))confirmed=false;
            JSONObject p=result.optJSONObject("playlist");
            if(p!=null)track(p.optJSONArray("tracks"),availableRefs);
            if(draft!=null&&LOOKUP_TRACK.equals(k)&&!draft.enough())confirmed=false;
            if(selection!=null&&selection.queuedDiscovery!=null&&DISCOVER.equals(k))confirmed=selection.queuedDiscovery.enough();
            else if(recommendation!=null&&DISCOVER.equals(k))confirmed=recommendation.enough();
            else if(DISCOVER.equals(k)&& (candidates.isEmpty()||desiredCount>0&&candidates.size()<desiredCount))confirmed=false;
            if(ANALYZE.equals(k)&&!result.optBoolean("ready",false))confirmed=false;
            if(HISTORY.equals(k)&& result.has("tracks") && result.optJSONArray("tracks").length()==0)confirmed=false;
        }
        if(recommendation!=null&&!blocked&&recommendation.needsCatalog())enable(LOOKUP);
        String value=confirmed?"verified":notExecuted?status:write?"unverified":
                recommendation!=null&&recommendation.hasRows()?"partial":"failed";
        JSONObject event=new JSONObject().put("name",name).put("step",k).put("state",value)
                .put("at",System.currentTimeMillis()).put("ignored",blocked).put("success",confirmed);
        event.put("write",write&&!blocked&&!notExecuted&&!result.optBoolean("reconciled"));
        if(k.equals(state.remove("active_effect")))event.put("route","goal_loop");
        for(String f:new String[]{"object_id","reused","already_present_count","all_present","reconciled","error","action","status","added_count","removed_count","minutes","remaining_ms","matched","requested","verified","source"})
            if(result.has(f))event.put(f,result.opt(f));
        if(write&&!blocked&&!notExecuted)event.put("args",args);
        events.put(event);while(events.length()>80)events.remove(0);
        state.put("calls",state.optInt("calls")+1).put("phase","running");
        if(blocked){rejected=true;return;}
        if(confirmed&&TIMER.equals(name)&&draft!=null&&draft.timed()){
            // A crash can leave the verified setter receipt durable but the
            // terminal checkpoint missing. A countdown is volatile: retain its
            // original deadline, not permission to start a fresh countdown.
            JSONObject proof=state.getJSONObject("in_flight").getJSONObject(k);
            if(result.has("deadline_at"))proof.getJSONObject("expected").put("deadline_at",result.getLong("deadline_at"));
            state.put("timer_proof",proof);
        }
        if(write&&(confirmed||notExecuted)||audit&&confirmed)state.getJSONObject("in_flight").remove(k);
        if(!confirmed){awaiting|="waiting_confirmation".equals(status);rejected|=notExecuted;failed|=!notExecuted;}
        if(required.contains(k)&&!verified.contains(k)){
            JSONObject step=steps.getJSONObject(k);
            step.put("state",value).put("tool",name);
            if(!"waiting_confirmation".equals(status))step.put("attempts",step.optInt("attempts",0)+1);
            if(confirmed){
                verified.add(k);
                if(audit){
                    settleByRead(AgentPlaylistDraft.CHECK,event);
                    receipts.add("写入回执中断，已回读核验《"+draft.boundName()+"》的歌曲和顺序 · 新增 "
                            +state.getJSONObject("draft_proof").getInt("added")+" 首，未重复写入");
                }
                if(draft!=null&&draft.targetStep().equals(k)){
                    state.put("draft_proof",draft.proof());
                    if(!write&&draft.reused()&&result.optBoolean("reused")){
                        receipts.add("已复用并核验歌单《"+draft.boundName()+"》");
                        if(draft.alreadyPresent()&&result.optBoolean("all_present")){
                            settleByRead(AgentPlaylistDraft.ADD,event);
                            receipts.add("所选 "+result.optInt("already_present_count")+" 首已在歌单中，未重复添加");
                        }
                    }
                }
                if(selection!=null&&selection.op==AgentSelection.Operation.SAVE
                        &&AgentSelection.CHECK.equals(k)&&result.optBoolean("all_present")){
                    settleByRead(selection.writeStep(),event);
                    receipts.add("已核验本机收藏（新增 0 首，原有 "+selection.keys().length()+" 首），未重复写入");
                }
            }
        }
    }
    /** One verified native read may prove another effect, not another tool
     * dispatch. A model success string or unrelated read can never do this. */
    private void settleByRead(String effect,JSONObject event)throws Exception{
        if(!required.contains(effect)||verified.contains(effect)||!ready(effect)||hasUncertain()
                ||event.optBoolean("write")||!event.optBoolean("verified")||!event.optBoolean("success")
                ||event.optBoolean("ignored"))throw new IllegalStateException("没有可匹配的状态回执");
        steps.getJSONObject(effect).put("state","verified").put("tool",event.getString("name")).put("satisfied_by_read",true);
        verified.add(effect);
        event.put("also_verified",effect);
    }
    void resume(JSONObject prior)throws Exception{
        if(!goal.equals(prior.getString("goal"))||prior.optString("id","").isEmpty())throw new IllegalStateException("无法读取任务断点");
        resumed=true;
        state.put("id",prior.getString("id")).put("in_flight",prior.getJSONObject("in_flight"))
                .put("calls",prior.optInt("calls",0));
        if(draft!=null&&draft.timed()&&!prior.getJSONObject("steps").has("timer")){
            state.put("resumable",false);
            throw new IllegalStateException("原任务没有定时步骤，已停止恢复。请重新选择歌曲与时间。");
        }
        if(draft!=null&&prior.has("draft_proof"))state.put("draft_proof",prior.getJSONObject("draft_proof"));
        JSONArray old=prior.getJSONArray("receipts");
        for(int i=0;i<old.length();i++){
            JSONObject event=old.getJSONObject(i);events.put(event);
            String k=event.optString("step");
            // Volatile reads must run again; song_refs are never restored across process death.
            boolean bound=AgentPlaylistDraft.BIND.equals(k)&&state.has("draft_proof")&&event.optBoolean("reused");
            if((writeStep(k)||bound)&&required.contains(k)&&!event.optBoolean("ignored",true)&&event.optBoolean("success",false)
                    &&event.optBoolean("verified",false)&&"verified".equals(event.optString("state"))){
                if(draft!=null&&draft.timed()&&"timer".equals(k)){
                    // Use the same read-only barrier as a lost acknowledgement.
                    // Old verification cannot stand in for live PlaybackService.
                    JSONObject open=state.getJSONObject("in_flight");
                    if(!open.has(k)){
                        JSONObject proof=prior.optJSONObject("timer_proof");
                        if(proof==null||!TIMER.equals(proof.optString("name"))||
                                proof.getJSONObject("expected").optInt("minutes",-1)!=requestedMinutes){
                            state.put("resumable",false);
                            throw new IllegalStateException("原定时凭据不符，未重复设置。");
                        }
                        open.put(k,proof);
                    }
                    continue;
                }
                verified.add(k);steps.getJSONObject(k).put("state","verified").put("tool",event.optString("name"));
                receipts.add(event.optBoolean("reused")?"保留已核验的原歌单，未重复创建":
                        "保留上次已核验的"+label(k)+"，未重复写入");
            }
        }
        if(draft!=null&&state.has("draft_proof")&&verified.contains(draft.targetStep())){
            if(required.contains(LOOKUP_TRACK)&&"verified".equals(prior.getJSONObject("steps").getJSONObject(LOOKUP_TRACK).optString("state"))){
                verified.add(LOOKUP_TRACK);
                steps.put(LOOKUP_TRACK,prior.getJSONObject("steps").getJSONObject(LOOKUP_TRACK));
            }
            if(draft.themed&&prior.getJSONObject("steps").getJSONObject(AgentPlaylistDraft.ADD).optBoolean("satisfied_by_read")){
                verified.add(AgentPlaylistDraft.ADD);
                steps.put(AgentPlaylistDraft.ADD,prior.getJSONObject("steps").getJSONObject(AgentPlaylistDraft.ADD));
            }
        }
        if(selection!=null&&(verified.contains(selection.writeStep())||state.getJSONObject("in_flight").has(selection.writeStep()))){
            for(String k:new String[]{QUEUE_VIEW,AgentSelection.CHECK})if(required.contains(k)){
                verified.add(k);steps.getJSONObject(k).put("state","verified");
            }
        }
        if(verified.contains("queue")||state.getJSONObject("in_flight").has("queue")){
            for(String key:new String[]{QUEUE_VIEW,DISCOVER,HISTORY,ANALYZE})if(required.contains(key)&&
                    "verified".equals(prior.getJSONObject("steps").getJSONObject(key).optString("state"))){
                verified.add(key);steps.getJSONObject(key).put("state","verified");
            }
        }
    }
    String stepLabel(String k){
        if(draft!=null&&draft.discovery!=null&&LOOKUP_TRACK.equals(k))return DISCOVER;
        if(draft!=null&&draft.themed&&AgentPlaylistDraft.CREATE.equals(k)){
            if(draft.reused())return "复用已有歌单";
            if(draft.id().isEmpty())return "确认目标歌单";
        }
        if(writeStep(k)&&steps.optJSONObject(k)!=null&&steps.optJSONObject(k).optBoolean("satisfied_by_read"))
            return "favorites".equals(k)?"歌曲已在收藏":"歌曲已在歌单";
        return label(k);
    }
    JSONObject publicSteps()throws Exception {
        JSONObject summary=new JSONObject();
        for(String key:required){
            JSONObject step=steps.getJSONObject(key);
            JSONObject out=new JSONObject().put("write",writeStep(key)).put("state",
                    awaiting&&!verified.contains(key)&&ready(key)?"waiting_confirmation":
                    "in_flight".equals(step.optString("state"))?"dispatched":step.optString("state","pending"));
            if(step.has("tool")&&allowed.contains(step.getString("tool")))out.put("tool",step.getString("tool"));
            summary.put(stepLabel(key),out);
        }
        return summary;
    }
    String outcome(){
        if(state.optBoolean("choice_pending"))return "waiting_confirmation";
        if(complete())return "completed";
        if(required.isEmpty()&&!failed&&!rejected&&!awaiting&&state.optBoolean("answered"))return "answered";
        if(awaiting)return "waiting_confirmation";
        if(hasUncertain()&&verified.stream().noneMatch(AgentTask::writeStep))return "unverified";
        if(!verified.isEmpty()||recommendation!=null&&recommendation.hasRows())return "partial";
        if(failed)return "failed";
        return rejected?"rejected":"failed";
    }
    static String label(String k){return switch(k){
        case "favorites" -> "收藏歌曲";case "play" -> "播放音乐";case "queue" -> "播放队列";case "control" -> "播放控制";
        case "taste" -> "音乐偏好";case "timer" -> "睡眠定时";case "mode" -> "听歌模式";
        case "create_playlist" -> "创建歌单";case "rename_playlist" -> "歌单改名";
        case "delete_playlist" -> "删除歌单";case "add_songs_to_playlist" -> "添加歌单歌曲";
        case "remove_songs_from_playlist" -> "移除歌单歌曲";case "reorder_playlist" -> "重排歌单";
        case "playlist" -> "歌单编辑";default -> k;
    };}
}
