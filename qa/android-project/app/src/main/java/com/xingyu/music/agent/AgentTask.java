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
    final AgentSelection selection;
    AgentSelection.Display displayed;
    int currentIndex=-1;
    final JSONObject state;
    final Set<String> required=new LinkedHashSet<>(), verified=new LinkedHashSet<>();
    final List<String> receipts=new ArrayList<>();
    private final Set<String> allowed=new LinkedHashSet<>();
    private final JSONObject steps=new JSONObject(), edges=new JSONObject();
    private final JSONArray events=new JSONArray();
    private final Set<String> availableRefs=new LinkedHashSet<>(), candidates=new LinkedHashSet<>();
    private final Set<String> knownQueue=new LinkedHashSet<>();
    boolean awaiting, rejected, failed;
    private boolean hasExplicitFollowUp;
    private String sourceRef;
    private final int desiredCount;
    private final int requestedMinutes;

    AgentTask(String input) throws Exception {this(input,null,false);}
    AgentTask(String input,AgentSelection.Display previous,boolean reconcileFavorites) throws Exception {
        selection=reconcileFavorites?AgentSelection.reconcileFavorites():AgentSelection.parse(input,previous);
        this.goal=input;
        this.desiredCount=number(input,"([0-9]{1,3}|[一二三四五六七八九十两])\\s*首(?:类似|相似|推荐|新歌|没听过|未听过)");
        this.requestedMinutes=minutes(java.text.Normalizer.normalize(input,java.text.Normalizer.Form.NFKC)
                .replaceAll("[《「“][^》」”]*[》」”]",""));
        state=new JSONObject().put("id",UUID.randomUUID().toString()).put("goal",input)
                .put("phase","running").put("steps",steps).put("dependencies",edges)
                .put("receipts",events).put("calls",0).put("in_flight",new JSONObject());
        if(selection==null)derive(AgentEvidence.intentText(input));
        else if(selection.op==AgentSelection.Operation.ASK){awaiting=true;need("确认歌曲");}
        else {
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
    private static int minutes(String s){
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
        for(String dep:dependencies)if(required.contains(dep))deps.put(dep);
        edges.put(key,deps);
    }
    private void derive(String text)throws Exception {
        Set<String> writes=AgentEvidence.required(text);
        hasExplicitFollowUp=any(text,"上一条","刚才","那几首","这几首","上面几首","刚推荐","上面那","它们","这首","那首","上面第","上一首推荐");
        if(AgentEvidence.blocked(text)||any(text,"不要读取","别读取","不要查询","不要调用工具"))return;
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
        if(writes.contains("queue") || any(text,"播放队列","待播队列","接下来的歌","播放列表","待播位置","队列里")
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
                for(String t:PLAYLIST_WRITES)if(AgentEvidence.permits(t,"",text)){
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
        if(any(text.replace("播放列表","").replace("播放队列",""),"在播放","在放","现在听","播放状态","播到哪","正在听","当前歌曲","当前曲目","现在放","现在播")&&!writes.contains("play")){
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
    boolean complete(){return verified.containsAll(required)&&!hasUncertain();}
    boolean hasUncertain(){return state.optJSONObject("in_flight").length()>0;}
    boolean needsPlanner(){return required.size()>=3||hasWrites()&&required.size()>=2 && !required.contains(QUEUE_VIEW);}
    String stepFor(String name,JSONObject args){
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
    boolean permitted(String name,JSONObject args){
        if(!allowed.contains(name))return false;
        String k=stepFor(name,args);
        if(!ready(k))return false;
        if(!AgentToolRegistry.isMutation(name,args))return true;
        if(!required.contains(k)||verified.contains(k)||state.optJSONObject("in_flight").has(k))return false;
        if(selection!=null)return TIMER.equals(name)?selection.withTimer:selection.accepts(name,args);
        if(!AgentEvidence.permits(name,args.optString("action",""),goal))return false;
        return true;
    }
    String checkTarget(String name,JSONObject args) {
        if(name.equals(TIMER)){
            if(requestedMinutes<0||requestedMinutes>720||requestedMinutes==0&&!any(goal,"取消定时","取消睡眠","取消原定时","关闭定时器")
                    ||args.optInt("minutes",-1)!=requestedMinutes)
                return "请核对定时分钟数，不能扩大或替换原指令";
        }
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
    JSONArray definitions(JSONArray all)throws Exception{
        JSONArray out=new JSONArray();
        for(int i=0;i<all.length();i++){
            JSONObject item=all.getJSONObject(i);String name=item.getJSONObject("function").getString("name");
            if(!allowed.contains(name))continue;
            String k=stepFor(name,new JSONObject());
            if(writeStep(k)&&(!ready(k)||verified.contains(k)||state.optJSONObject("in_flight").has(k)))continue;
            if(DISCOVER.equals(k)&&!ready(k))continue;
            out.put(item);
        }
        return out;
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
        Set<String> left=new LinkedHashSet<>(required);left.removeAll(verified);
        return "当前目标："+goal+"；已核验："+verified+"；待完成："+left+"；依赖："+edges+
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
        boolean confirmed=result.optBoolean("success",false)&&(!write||result.optBoolean("verified",false));
        boolean notExecuted="not_executed".equals(status)||"waiting_confirmation".equals(status);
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
                }else if((DISCOVER.equals(k)||LOOKUP_TRACK.equals(k))&&result.has("tracks"))
                    displayed=new AgentSelection.Display(AgentSelection.Source.RESULTS,result.getJSONArray("tracks"));
            }
            track(result.optJSONArray("queue"),knownQueue);
            track(result.optJSONArray("tracks"),availableRefs);
            if(DISCOVER.equals(k))track(result.optJSONArray("tracks"),candidates);
            JSONObject p=result.optJSONObject("playlist");
            if(p!=null)track(p.optJSONArray("tracks"),availableRefs);
            if(DISCOVER.equals(k)&& (candidates.isEmpty()||desiredCount>0&&candidates.size()<desiredCount))confirmed=false;
            if(ANALYZE.equals(k)&&!result.optBoolean("ready",false))confirmed=false;
            if(HISTORY.equals(k)&& result.has("tracks") && result.optJSONArray("tracks").length()==0)confirmed=false;
        }
        String value=confirmed?"verified":notExecuted?status:write?"unverified":"failed";
        JSONObject event=new JSONObject().put("name",name).put("step",k).put("state",value)
                .put("at",System.currentTimeMillis()).put("ignored",blocked).put("success",confirmed);
        for(String f:new String[]{"error","action","status","added_count","removed_count","minutes","remaining_ms","matched","requested","verified","source"})
            if(result.has(f))event.put(f,result.opt(f));
        if(write&&!blocked&&!notExecuted)event.put("args",args);
        events.put(event);while(events.length()>80)events.remove(0);
        state.put("calls",state.optInt("calls")+1).put("phase","running");
        if(blocked){rejected=true;return;}
        if(write&&(confirmed||notExecuted))state.getJSONObject("in_flight").remove(k);
        if(!confirmed){awaiting|="waiting_confirmation".equals(status);rejected|=notExecuted;failed|=!notExecuted;}
        if(required.contains(k)&&!verified.contains(k)){
            steps.getJSONObject(k).put("state",value).put("tool",name);
            if(confirmed)verified.add(k);
        }
    }
    void resume(JSONObject prior)throws Exception{
        if(!goal.equals(prior.getString("goal"))||prior.optString("id","").isEmpty())throw new IllegalStateException("无法读取任务断点");
        state.put("id",prior.getString("id")).put("in_flight",prior.getJSONObject("in_flight"))
                .put("calls",prior.optInt("calls",0));
        JSONArray old=prior.getJSONArray("receipts");
        for(int i=0;i<old.length();i++){
            JSONObject event=old.getJSONObject(i);events.put(event);
            String k=event.optString("step");
            // Volatile reads must run again; song_refs are never restored across process death.
            if(writeStep(k)&&required.contains(k)&&!event.optBoolean("ignored",true)&&event.optBoolean("success",false)
                    &&event.optBoolean("verified",false)&&"verified".equals(event.optString("state"))){
                verified.add(k);steps.getJSONObject(k).put("state","verified").put("tool",event.optString("name"));
                receipts.add("保留上次已核验的"+label(k)+"，未重复写入");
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
    String outcome(){
        if(state.optBoolean("choice_pending"))return "waiting_confirmation";
        if(complete())return required.isEmpty()&&failed?"failed":"completed";
        if(awaiting)return "waiting_confirmation";
        if(hasUncertain()&&verified.stream().noneMatch(AgentTask::writeStep))return "unverified";
        if(!verified.isEmpty())return "partial";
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
