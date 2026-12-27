package com.xingyu.music.agent;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.xingyu.music.agent.AgentEvidence.any;

/** A selection is a source + a bounded slice, never a query string or a model-provided id.
 * Data originates only in native read receipts. Visible text is never a capability. */
final class AgentSelection {
    enum Source { QUEUE, RESULTS, CURRENT, FAVORITES }
    enum Operation { PLAY, SAVE, CHECK, ASK, INSPECT, PLACE, TO_PLAYLIST }
    static final String FAVORITES="get_favorites", SAVE="add_to_favorites", PLAY="play_selected_track";
    static final String CHECK="核对本机收藏";
    private static final Pattern SLICE=Pattern.compile("(第|前面?)([0-9]+|[零一二两三四五六七八九十百]+)(?:个|首|曲|支|条|号|位|$)");
    private static final Pattern TITLE=Pattern.compile("《([^》]+)》");

    /** At most the displayed rows of one still-open conversation. Never reconstructed
     * from old chat prose, other sessions, or a model's claimed song_ref. */
    static final class Display {
        final Source source;
        final JSONArray rows;
        final long created;
        private record Batch(JSONArray rows,long created){}
        // Old batches carry only native rows. Never retain a linked chain of Displays.
        private final java.util.List<Batch> recommendations=new java.util.ArrayList<>();
        Display(Source source,JSONArray rows){this(source,rows,System.nanoTime());}
        private Display(Source source,JSONArray rows,long created){this.source=source;this.rows=rows;this.created=created;}
        boolean recommended(){return fresh()&&!recommendations.isEmpty();}
        void publishRecommendation(Display earlier){
            if(source!=Source.RESULTS||rows.length()==0||rows.length()>20||!recommendations.isEmpty())return;
            recommendations.add(new Batch(rows,created));
            int count=rows.length();
            if(earlier!=null)for(Batch batch:earlier.recommendations){
                count+=batch.rows.length();
                if(count>20||!fresh(batch.created))break;
                recommendations.add(batch);
            }
        }
        // Only a whole suffix of explicitly continued batches can satisfy “这 N 首”.
        // Keep the oldest timestamp so confirmation never extends a recording's lifetime.
        Display wholeBatches(int wanted)throws Exception{
            if(wanted<=rows.length()||wanted>20)return this;
            int total=0;
            for(int i=0;i<recommendations.size();i++){
                Batch batch=recommendations.get(i);
                if(!fresh(batch.created))break;
                total+=batch.rows.length();
                if(total>wanted)break;
                if(total!=wanted)continue;
                JSONArray combined=new JSONArray();
                for(int j=i;j>=0;j--){
                    JSONArray group=recommendations.get(j).rows;
                    for(int k=0;k<group.length();k++)combined.put(group.getJSONObject(k));
                }
                return new Display(Source.RESULTS,combined,batch.created);
            }
            return this;
        }
        void rememberIdentities(Set<String> seen){
            for(Batch batch:recommendations){
                if(!fresh(batch.created))break;
                for(int i=0;i<batch.rows.length();i++){
                    JSONObject s=batch.rows.optJSONObject(i);
                    if(s!=null)seen.add(com.xingyu.music.data.DiscoveryIdentity.key(s.optString("title"),s.optString("artist")));
                }
            }
        }
        private static boolean fresh(long stamp){return System.nanoTime()-stamp<20L*60*1_000_000_000L;}
        boolean fresh(){return fresh(created);}
        String render(int total,int current){
            String label=switch(source){
                case QUEUE -> "当前播放队列";
                case FAVORITES -> "本机收藏";
                default -> "歌曲";
            };
            StringBuilder b=new StringBuilder(label+"（"+total+" 首"+(total>rows.length()?"，显示前 "+rows.length()+" 首":"")+"）");
            for(int i=0;i<rows.length();i++){
                JSONObject row=rows.optJSONObject(i);
                b.append("\n").append(i+1).append(". **").append(row.optString("title"))
                    .append("** — ").append(row.optString("artist"));
                if(i==current)b.append("（当前曲目）");
            }
            return b.toString();
        }
    }

    final Operation op;
    final Source source;
    final int start,count;
    final String reason;
    final Display previous;
    final Set<String> titles=new LinkedHashSet<>();
    boolean picker, multiple, freshRecommendations, withTimer, byTitle, titleFromQueue, existingOnly;
    int exactPickCount;
    boolean catalogBatch;
    AgentRecommendation queuedDiscovery;
    private String playlist="",artistHint="";
    boolean routing(){return op==Operation.PLACE||op==Operation.TO_PLAYLIST;}
    JSONArray approvedRows(){return choiceSnapshot;}
    private int[] chosen;
    private JSONArray choiceSnapshot;
    private JSONArray refs=new JSONArray();
    private JSONArray keys=new JSONArray();

    private AgentSelection(Operation op,Source source,int start,int count,Display previous,String reason){
        this.op=op;this.source=source;this.start=start;this.count=count;this.previous=previous;this.reason=reason;
    }
    static AgentSelection proposal(Operation op,Display source,int[] indices)throws Exception{
        AgentSelection pick=new AgentSelection(op,Source.RESULTS,0,indices.length,source,"");
        pick.choose(indices,new JSONArray(source.rows.toString()));
        return pick;
    }
    static AgentSelection reconcileFavorites(){
        return new AgentSelection(Operation.SAVE,Source.RESULTS,0,0,null,"");
    }
    private static AgentSelection ask(String reason){
        return new AgentSelection(Operation.ASK,null,0,0,null,reason);
    }
    private static int number(String s){
        try {
            if(s.matches("[0-9]+"))return Integer.parseInt(s);
            s=s.replace('两','二');
            if(s.length()==1&&!"十".equals(s))return "零一二三四五六七八九".indexOf(s);
            if(!s.matches("[一二三四五六七八九]?十[一二三四五六七八九]?"))return -1;
            return 10*(s.startsWith("十")?1:number(s.substring(0,1)))+(s.endsWith("十")?0:number(s.substring(s.length()-1)));
        }catch(NumberFormatException invalid){return -1;}
    }

    static AgentSelection parse(String input,Display prior){
        AgentQueuePlacement.NamedMove named=AgentQueuePlacement.namedMove(input);
        if(named!=null){
            if(named.timerMinutes()==-2)return ask("请明确一个停播倒计时（1–720 分钟），未更改队列或定时。");
            if(named.source().equals(named.anchor()))return ask("不能把歌曲移到它自己前后，未更改队列或定时。");
            AgentSelection pick=new AgentSelection(Operation.PLACE,Source.RESULTS,0,1,null,"");
            pick.byTitle=true;pick.existingOnly=true;
            pick.titles.add(named.source());
            pick.withTimer=named.timerMinutes()>0;
            return pick;
        }
        String s=java.text.Normalizer.normalize(input,java.text.Normalizer.Form.NFKC).replaceAll("\\s+","");
        // Only split off a complete, positive timer clause. Other mixed requests stay on
        // the normal planner path instead of being truncated to just their first action.
        Matcher timer=Pattern.compile("[,。;]?(?:然后|接着|并且|再|并)(?:设置|设定)?(?:[0-9]{1,3}|[零〇一二两三四五六七八九十百]{1,6})分钟后(?:暂停|停止播放)[。!]?$").matcher(s);
        boolean timed=timer.find();
        AgentSelection pick=parseSingle(timed?s.substring(0,timer.start()):s,prior);
        if(timed&&pick!=null){
            if(pick.op==Operation.INSPECT||pick.op==Operation.CHECK)return null;
            pick.withTimer=true;
        }
        return pick;
    }

    // A pointer to an already visible list is not a catalog query. Resolve source and
    // destination separately; neither the model nor a playlist title supplies a song id.
    private static final Pattern ROUTE=Pattern.compile(
        "^(?:请|麻烦)?(?:帮我)?(?:让我|由我|我来)?(?:把|将|从)?((?:当前|我的)?(?:播放)?(?:队列|列表)|刚推荐|上面|搜索结果|刚才推荐|刚刚推荐|推荐结果)(?:里|中|里面)?(?:的)?"
        +"((?:让我|由我|我来)?(?:选择|选|挑选|挑)(?:(?:[0-9]+|[一二两三四五六七八九十百]+)首|几首|多首|歌曲)|(?:第|前)(?:[0-9]+|[一二两三四五六七八九十百]+)首|《[^》]+》)(?:歌曲|歌)?"
        +"[,。;]?(?:添加到|加进|加入|加到|放到|放在|插入)(?:我的)?(歌单(?:《([^》]+)》)?|《([^》]+)》歌单|(?:播放)?队列|待播列表|下一首|队尾)[。!]?$");
    private static AgentSelection route(String s,Display prior){
        // Use the same read-only recommendation port and explicit picker as play/save.
        // Prior results and a request for fresh results must never be confused.
        boolean fresh=s.matches("^(?:请|帮我)?推荐几首[^,。;]{0,24}[,。;]?(?:让我|我来|由我)(?:挑|选).+")
                &&!any(AgentEvidence.intentText(s),"不要","别","不用","不许","不需要","不想","禁止","不播放","取消","如果","删除","移除");
        if(fresh)s=s.replaceFirst("^.*?(?=(?:让我|我来|由我)(?:挑|选))","推荐结果");
        Matcher m=ROUTE.matcher(s);
        if(!m.matches())return null;
        String from=m.group(1),which=m.group(2),to=m.group(3);
        boolean toPlaylist=to.endsWith("歌单")||to.startsWith("歌单");
        boolean local=from.endsWith("队列")||from.endsWith("列表");
        if(!fresh&&!local&&(prior==null||prior.source!=Source.RESULTS||!prior.fresh()))
            return ask("没有可核对的近期推荐或搜索结果，请先查看歌曲。");
        // Never interpret the ordinal of a source song as its new destination.
        Matcher slice=SLICE.matcher(which);
        int first=0,count=1;
        boolean numbered=slice.matches();
        if(numbered){
            int n=number(slice.group(2));
            if(n<=0||n>100)return ask("请指定可核对的来源序号。");
            if("第".equals(slice.group(1)))first=n-1;else count=n;
            if(count>20)return ask("一次最多选择 20 首歌曲。");
        }
        AgentSelection pick=new AgentSelection(toPlaylist?Operation.TO_PLAYLIST:Operation.PLACE,
                local?Source.QUEUE:Source.RESULTS,first,count,local||fresh?null:prior,"");
        pick.freshRecommendations=fresh;
        if(which.startsWith("《"))pick.titles.add(which.substring(1,which.length()-1));
        else if(!numbered){
            pick.picker=true;
            Matcher exact=Pattern.compile("([0-9]+|[一二两三四五六七八九十百]+)首").matcher(which);
            if(exact.find()){
                pick.exactPickCount=number(exact.group(1));
                if(pick.exactPickCount<=0||pick.exactPickCount>20)return ask("一次请选择 1 到 20 首歌曲。");
            }
            pick.multiple=pick.exactPickCount>1||any(which,"几首","多首","歌曲");
        }
        if(toPlaylist)pick.playlist=m.group(4)!=null?m.group(4):m.group(5)!=null?m.group(5):"";
        return pick;
    }

    // Native command for an exact set of quoted titles or a reference to the
    // last *rendered* catalog. The destination is deliberately not a source.
    // Other language still goes through tool reasoning and the same preflight.
    private static final Pattern ANCHORED=Pattern.compile(
            "^(?:请|麻烦)?(?:帮我|给我)?(?:把|将)(.{1,500}?)(?:按(?:照)?(?:原|这个|当前)?顺序|依次)?"
            +"(?:插在|插到|插入|加在|加到|加入|放在|放到|排到|排在|接在|移动到|移到|挪到)"
            +"(?:当前)?(?:播放)?(?:队列(?:中|里)?的?)?(?:[^《》,。;!?]{1,40}的)?《[^《》]{1,120}》(?:的)?(?:后面|后边|之后|后|前面|前边|之前|前)"
            +"(?:[,。;]?(?:别切歌|不要切歌|不切歌|不要播放|不播放|别播放|给我预览|先预览|让我调序)){0,2}[。!]?$");
    private static final Pattern RECENT_BATCH=Pattern.compile(
            "^(?:(?:刚才|刚刚|刚|上面|上一轮)?(?:推荐(?:结果)?|搜到|搜索结果|列出)?的?)?(前|这|那)([0-9]{1,3}|[一二两三四五六七八九十]{1,3}|几)首(?:歌曲|歌|曲子)?$");
    private static final Pattern NAMED_BATCH=Pattern.compile(
            "^(?:(?:当前)?(?:播放)?队列(?:里|中)?的?)?《[^《》]{1,120}》(?:[、,和与]?《[^《》]{1,120}》){0,19}$");
    private static AgentSelection anchored(String raw,Display prior){
        if(!raw.contains("《"))return null;
        Matcher request=ANCHORED.matcher(raw);
        if(!request.matches())return null;
        String masked=AgentEvidence.intentText(raw);
        if(any(masked,"不想","不要插","别插","不许","取消","怎么","如果","假如","举例","可否","是否","禁止"))return null;
        String from=request.group(1);
        Matcher recent=RECENT_BATCH.matcher(from);
        boolean move=any(masked,"挪到","移动到","移到");
        if(recent.matches()){
            if(prior==null||prior.source!=Source.RESULTS||!prior.fresh())
                return ask("没有可核对的近期推荐或搜索结果，请先查看歌曲。");
            if(move)return ask("要移动已有歌曲，请指定队列里的曲名，不会把移动改成添加。");
            int n="几".equals(recent.group(2))?prior.rows.length():number(recent.group(2));
            if(n<=0||n>20||n>prior.rows.length())return ask("请从刚才列出的歌曲中指定 1 到 20 首。");
            AgentSelection chosen=new AgentSelection(Operation.PLACE,Source.RESULTS,0,n,prior,"");
            if(!"前".equals(recent.group(1))&&n!=prior.rows.length()){
                // “这三首” in a five-row display is not “前三首”.
                chosen.picker=true;chosen.multiple=n>1;chosen.exactPickCount=n;
            }
            return chosen;
        }
        if(!NAMED_BATCH.matcher(from).matches())return null;
        AgentSelection chosen=new AgentSelection(Operation.PLACE,Source.RESULTS,0,1,null,"");
        chosen.byTitle=true;
        chosen.existingOnly=move||!from.startsWith("《");
        Matcher names=TITLE.matcher(from);
        while(names.find())if(!chosen.titles.add(names.group(1)))return ask("指定了重复的曲名，请确认不同的录音或序号。");
        chosen.catalogBatch=chosen.titles.size()>1;
        return chosen;
    }
    static boolean nativeAnchor(String input){
        String s=java.text.Normalizer.normalize(input,java.text.Normalizer.Form.NFKC)
                .replaceAll("\\s+","").replace('「','《').replace('」','》').replace('“','《').replace('”','》');
        return anchored(s,null)!=null;
    }
    /** Project each explicit song to a unique native recording. Ambiguous
     * sources never silently take the top catalog hit. */
    JSONObject uniqueTitle(String title,JSONArray rows)throws Exception{
        JSONObject match=null;
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.getJSONObject(i);
            if(!matches(title,row))continue;
            if(match!=null&&!sameRecording(match,row))
                throw new IllegalArgumentException("找到多条《"+title+"》录音，请先指定准确版本，未更改队列。");
            match=row;
        }
        return match;
    }

    // A fully specified, positive move/insert has no unresolved semantic slot.
    // Resolve its object from the live queue first. Never execute a fragment of
    // a negative, explanatory or multi-goal utterance as a positive command.
    private static final Pattern PLACE_TITLE=Pattern.compile(
            "^(?:请|麻烦)?(?:帮我|给我)?(?:把|将)?(?:([^《》,。;:!?]{1,60})的)?《([^《》]{1,120})》(?:这首歌|这首|这首曲子)?"
            +"(排|放|加|插|移|挪|移动|挪动)(?:在|到|入|进|至)([^,。;!?]{1,60}?)"
            +"(?:[,。;]?(?:(?:当前|现在)(?:这首|曲目|这首歌)(?:别动|不要动|不变|照常播放)|(?:别|不要|不用)切歌))?"
            +"(?:[,。;]?(?:操作后|完成后|放好后|然后|并)?(?:告诉我|告诉下我|告知我|核对一下|核对)(?:它|这首歌)?(?:实际|现在|最终)?(?:排在|排|是|在)?(?:待播|队列)?第几(?:位|首|个位置)?)?[。!]?$");
    private static AgentSelection namedPlacement(String raw){
        Matcher name=PLACE_TITLE.matcher(raw);
        if(!name.matches()||!AgentQueuePlacement.singleDestination(name.group(4)))return null;
        String artist=name.group(1);
        if(artist!=null&&any(artist,"不","别","举例","假设","假如","怎么","如何","为什么","禁止","取消","如果","是否","仅","只想"))return null;
        AgentQueuePlacement.Intent position;
        try{position=AgentQueuePlacement.interpret(raw,java.util.Collections.emptyList());}
        catch(IllegalArgumentException invalid){return ask("请核对待播序号，未更改队列。");}
        if(position.kind!=AgentQueuePlacement.Kind.UPCOMING&&position.kind!=AgentQueuePlacement.Kind.FINAL)
            return ask("需要确认是从当前曲目往后数，还是从队列第一首开始数。");
        AgentSelection pick=new AgentSelection(Operation.PLACE,Source.RESULTS,0,1,null,"");
        pick.byTitle=true;pick.titles.add(name.group(2));
        if(artist!=null)pick.artistHint=artist;
        pick.existingOnly=name.group(3).startsWith("移")||name.group(3).startsWith("挪");
        return pick;
    }
    String catalogQuery(){return (artistHint.isEmpty()?"":artistHint+" ")+titles.iterator().next();}
    boolean containsTitle(JSONArray rows)throws Exception{
        if(!byTitle||rows==null)return false;
        for(int i=0;i<rows.length();i++)if(matches(titles.iterator().next(),rows.getJSONObject(i)))return true;
        return false;
    }
    // Resolve pointers only against a list actually rendered by this session.
    // A quoted playlist name, a negation or another action cannot match this grammar.
    private static final Pattern RESULT_QUEUE=Pattern.compile(
            "^(?:请|麻烦)?(?:帮我)?(?:把|将)?"
            +"((?:(?:刚刚|刚才|刚|上一轮)?(?:推荐(?:结果)?|搜到|搜索结果|列出)|上面|刚才)(?:的)?)?"
            +"(?:(这|那|前|第)?([0-9]{1,3}|[一二两三四五六七八九十百]{1,4}|几)首(?:歌曲|歌|曲子)?"
            +"|(这些|那些|它们|这批|那批|全部)(?:歌曲|歌|曲子)?)?"
            +"(?:都|全部)?(?:按顺序|按原顺序)?(?:添加到|加进|加入到?|加到|放到|放在|插入|排到)"
            +"(?:我的)?(接下来(?:要)?播放(?:的?(?:歌单|播放列表|列表|队列))?|下一首(?:播放)?|待播(?:列表|队列)|播放队列|队尾)(?:里|中)?[。!]?$");
    // Bind a fully specified discovery prefix to a single explicit destination.
    // Never queue partial, keyword-only or unrequested substitutes.
    private static final Pattern DISCOVER_NEXT=Pattern.compile(
            "^([^,;。!?]{1,90})[,;]?(?:然后|并且|并|再)?(?:加入|加到|放到)(?:接下来播放|下一首|队尾)[。!]?$");
    private static AgentSelection discoverNext(String raw){
        Matcher m=DISCOVER_NEXT.matcher(raw);
        if(!m.matches()||any(m.group(1),"不要","别","不","只","吗","先","如果","不用","无需","禁止"))return null;
        AgentRecommendation source=AgentRecommendation.parse(m.group(1));
        if(source==null||!source.inRange()||source.count<1)return null;
        AgentSelection pick=new AgentSelection(Operation.PLACE,Source.RESULTS,0,source.count,null,"");
        pick.freshRecommendations=true;
        pick.queuedDiscovery=source;
        return pick;
    }

    private static AgentSelection resultQueue(String raw,Display prior){
        Matcher m=RESULT_QUEUE.matcher(raw);
        if(!m.matches())return null;
        String pointer=m.group(1),which=m.group(2),amount=m.group(3);
        if(pointer==null&&m.group(4)==null&&which==null){
            // The standalone composer chip means all displayed results.
            if(amount!=null||!raw.matches("(?:请|帮我)?加入接下来播放[。!]?"))return null;
        }
        if(prior==null||prior.source!=Source.RESULTS||!prior.fresh())
            return ask("没有可核对的近期推荐或搜索结果，请先查看歌曲。");
        int total=prior.rows.length(),start=0,count=total;
        if(amount!=null&&!"几".equals(amount)){
            int n=number(amount);
            if(n<=0||n>total)return ask("刚才只列出了 "+total+" 首，请确认要加入哪些歌曲。");
            if("第".equals(which)){start=n-1;count=1;}
            else if("前".equals(which))count=n;
            else if(n!=total)return ask("刚才列出了 "+total+" 首，请说明是前 "+n+" 首还是其他歌曲。");
        }else if("第".equals(which)||"前".equals(which))return ask("请指定明确的歌曲序号或数量。");
        if(count<1||count>20)return ask("请从刚才的结果中指定 1 到 20 首歌曲。");
        return new AgentSelection(Operation.PLACE,Source.RESULTS,start,count,prior,"");
    }

    private static AgentSelection parseSingle(String s,Display prior){
        String raw=s.replace('「','《').replace('」','》').replace('“','《').replace('”','》');
        s=AgentEvidence.intentText(raw);
        if(AgentEvidence.blocked(s)||any(s,"不要读取","别读取","不要调用","怎么用","如何使用"))return null;
        // Never collapse reverse or noncontiguous references to the first ordinal.
        if(AgentSemanticPlan.complex(raw)&&!any(raw,"《","队列第","播放列表第","搜索","推荐几首")&&
                (prior==null||prior.source==Source.RESULTS))
            return ask("请先查看推荐或搜索结果，再确认要选的歌曲。");
        AgentSelection fresh=discoverNext(raw);
        if(fresh!=null)return fresh;
        AgentSelection batch=resultQueue(raw,prior);
        if(batch!=null)return batch;
        AgentSelection anchor=anchored(raw,prior);
        if(anchor!=null)return anchor;
        AgentSelection namedPosition=namedPlacement(raw);
        if(namedPosition!=null)return namedPosition;
        AgentSelection route=route(raw,prior);
        if(route!=null)return route;
        String verbs=s.replace("播放列表","").replace("播放队列","").replace("播放清单","").replace("正在播放","").replace("正在放","");
        boolean favorites=any(s,"收藏","红心","喜欢列表","我喜欢的音乐");
        boolean queue=any(s,"播放列表","队列","播放清单","待播列表");
        boolean result=any(s,"推荐","搜到","搜索结果","上面","刚才列","刚刚列","刚发","选项");
        boolean current=any(s,"正在播放","正在听","现在放","正放","当前","这首")&&!queue&&!result;
        // Explicitly negative, informational, or mixed commands never become positive
        // single-list writes by merely mentioning a number and a capability.
        boolean negative=any(s,"不要","别","不用","不许","不需要","禁止","不播放","不放","不收藏","取消","移出","删除","去掉","移除","先不","不想","没有让","没让","还没","没说","不准","举例","如果","假如","只是","只想看","除了","除外");
        boolean query=any(s,"哪首","什么","有没有","了没","没呀","没啊","没呢","没看到","没有","是否","怎么","如何","查一","核对","看看","列出","列表呢","有几首","有多少","成功吗","了吗","吗","？","?");
        boolean edit=any(s,"加到队","插入","插到","下第","待播第","之后","前面加","移动","挪到","移到","调到第","移除","删除","定时","分钟后","小时后","再设置","再帮我","下一首","上一首","排序","加入队列");
        Matcher slice=SLICE.matcher(s);
        boolean sliced=slice.find();
        boolean wantsPick=any(s,"选一首","挑一首","选择一首","选几首","挑几首","选歌曲","挑歌曲","让我选","我来选","自己选","自己挑","让我挑","给我选","供我选","点选","选择面板");
        boolean favoriteRead=favorites&&any(s,"没","不在","找不到","查","看","核对","列出","有哪些","有什么","几首","多少","是否","了吗","在哪","有吗","呢","显示");
        boolean play=any(verbs,"播放","放一下","放下","我要听","我想听","想听","切到","切换到","跳到","来一首","来个","听听","帮我放","给我放","播一下","播第","听第","放第","放这","播这","来第")||verbs.endsWith("放")||verbs.endsWith("播");
        // A request to *choose from new recommendations* authorizes discovery, not a
        // speculative play/save of the first hit. A plain "give me choices" is read-only.
        if(wantsPick&&any(s,"推荐","找几首新歌")&&!queue&&!edit&&!any(s,"刚才","刚刚","刚推荐","上面","搜到","搜索结果",
                "不要推荐","别推荐","别给我推荐","不要给我推荐","不用推荐","不想推荐","不推荐","取消","举例","假如","如果","怎么","如何","为什么","撤销","移除","删除","歌单","定时")){
            boolean explicitSave=!negative&&favorites&&any(s,"收藏","加红心","加入喜欢");
            boolean explicitPlay=!negative&&play;
            if(explicitSave&&explicitPlay)return ask("想播放还是收藏？请先指定一个动作。");
            AgentSelection pick=new AgentSelection(explicitSave?Operation.SAVE:explicitPlay?Operation.PLAY:Operation.INSPECT,Source.RESULTS,0,1,null,"");
            pick.picker=true;pick.freshRecommendations=true;pick.multiple=explicitSave&&any(s,"几首","多首");
            return pick;
        }
        if(favoriteRead&&!wantsPick&&!edit&&!any(s,"不要看","别看","不用看","不要查","别查","不许查")&&!any(s,"如何","怎么用")&&
                (query||!play)&&!any(s,"推荐几","帮我推荐","分析我","打开网页","歌单里"))
            return new AgentSelection(Operation.CHECK,Source.FAVORITES,0,0,prior,"");
        if(negative||query||edit||any(s,"歌单","加入接下来","排到","放到队","放在队","记住","记忆","偏好","搜索一下","帮我搜","再给我推荐","然后","并且","同时"))return null;
        boolean save=favorites&&(any(s,"保存","加到","加入","添加","放到","放进","存进","存到","收藏起来","收藏一下","收进","点个红心","点红心","标红心","加个红心","加红心","放入","存入","收藏吧","都收藏","给我收藏","帮我收藏")
                ||s.startsWith("收藏")||s.endsWith("收藏")||s.endsWith("收藏了吧"));
        if(save&&play&&!any(s,"正在播放","正在放"))return ask("请把播放和收藏分开说明，以免选错歌曲。");
        if(!save&&!play)return null;
        if(sliced&&s.contains("《")&&!save)return null; // e.g. a real song entitled 《第七首》
        if(play&&favorites&&!save)return null;
        boolean listIntent=queue||result||prior!=null;
        if(!sliced&&!save&&!(play&&listIntent&&(wantsPick||s.contains("《"))))return null;
        if(sliced&&s.matches(".*(?:第|前)[0-9零一二两三四五六七八九十百]+(?:首|个)?(?:和|与|、|到|至|,)[0-9零一二两三四五六七八九十百]+.*"))
            return ask("请一次指定一个序号，或连续的前几首。");
        int start=0,count=1;
        boolean named=false;
        if(sliced){
            int n=number(slice.group(2));
            boolean prefix=!"第".equals(slice.group(1));
            if(n<=0||n>100||prefix&&n>20||slice.find())return ask("请指定一个有效序号，批量收藏一次最多 20 首。");
            if(prefix&&play)return ask("要从第几首开始播放？我没有更改队列。");
            if(prefix)count=n;else start=n-1;
            current=false;
        }else if(s.contains("《"))named=true;
        else if(!current&&!wantsPick&&!listIntent)return ask("请说明要收藏哪首歌，例如刚才列表中的第几首。");
        if(prior!=null&&!prior.fresh())return ask("上次列表已过期，请先重新查看列表。");
        Source source=current?Source.CURRENT:queue?Source.QUEUE:prior!=null?prior.source:!result&&play?Source.QUEUE:Source.RESULTS;
        if(result&&!queue&&(prior==null||prior.source!=Source.RESULTS))return ask("没有可核对的推荐或搜索列表，请先查看歌曲。");
        if(source==Source.RESULTS&&prior==null)return ask("没有可核对的歌曲列表。请先查看推荐、搜索结果或播放队列。");
        if(source==Source.FAVORITES)return ask("请说明是播放队列还是推荐结果中的歌曲。");
        AgentSelection pick=new AgentSelection(save?Operation.SAVE:Operation.PLAY,source,start,count,prior,"");
        if(!sliced&&!named&&!current&&(wantsPick||save&&listIntent)){
            pick.picker=true;pick.multiple=save&&any(s,"几首","多首","选歌曲","挑歌曲");
        }
        if(named){
            Matcher names=TITLE.matcher(raw);
            while(names.find())pick.titles.add(names.group(1));
            if(pick.titles.size()==1){
                String prefix=raw.substring(0,raw.indexOf('《')).replaceFirst(
                        "^.*(?:队列|列表|清单|推荐|搜索结果|上面)(?:里面的|里的|中的|里面|里|中|的)?","");
                if(prefix.endsWith("的")&&prefix.length()>1)pick.artistHint=prefix.substring(0,prefix.length()-1);
            }
            if(play&&!save&&pick.titles.size()>1)return ask("请指定要播放的其中一首，不会自动播放最后一首。");
            if(pick.titles.isEmpty()||pick.titles.size()>20||source!=Source.RESULTS&&source!=Source.QUEUE)return ask("请从刚才列出的歌曲中指定准确名称或序号。");
        }
        return pick;
    }

    String writeTool(){return switch(op){
        case SAVE -> SAVE;case PLACE -> "add_to_queue";case TO_PLAYLIST -> "add_songs_to_playlist";
        default -> source==Source.QUEUE?"edit_play_queue":PLAY;
    };}
    String writeStep(){return switch(op){
        case SAVE -> "favorites";case PLACE -> "queue";case TO_PLAYLIST -> writeTool();default -> "play";
    };}
    private boolean matches(String title,JSONObject row){
        return AgentQueuePlacement.sameTitle(title,row.optString("title"))&&
                (artistHint.isEmpty()||AgentQueuePlacement.sameTitle(artistHint,row.optString("artist"))
                        ||AgentTrackMatcher.matches(artistHint+"《"+title+"》",row.optString("title"),row.optString("artist")));
    }
    private static boolean sameRecording(JSONObject a,JSONObject b){
        return a.optString("key").equals(b.optString("key"))&&a.optString("song_ref").equals(b.optString("song_ref"));
    }
    boolean staleQueue(JSONArray rows)throws Exception{
        if((source!=Source.QUEUE&&!byTitle)||choiceSnapshot==null)return false;
        if(rows.length()!=choiceSnapshot.length())return true;
        for(int i=0;i<rows.length();i++)
            if(!sameRecording(rows.getJSONObject(i),choiceSnapshot.getJSONObject(i)))return true;
        return false;
    }
    JSONArray refresh(JSONArray rows)throws Exception{
        chosen=null;choiceSnapshot=null;
        // Re-confirm the requested source, never silently substitute what now occupies
        // an ordinal. A fixed slice remains fixed: it is not an unrestricted picker.
        if(!picker&&titles.isEmpty()){
            JSONArray options=new JSONArray();
            if(count==1&&start<rows.length())
                options.put(new JSONObject(rows.getJSONObject(start).toString()).put("track_number",start+1));
            return options;
        }
        return options(rows,true);
    }
    /** Return only verifiable candidates. A successful exact reference/ordinal needs no extra tap. */
    JSONArray options(JSONArray rows)throws Exception{return options(rows,false);}
    private JSONArray options(JSONArray rows,boolean refreshed)throws Exception{
        JSONArray options=new JSONArray();
        if(chosen!=null||rows==null||!picker&&titles.size()!=1)return options;
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.getJSONObject(i);
            if((picker||matches(titles.iterator().next(),row))&&!row.optString("key").isEmpty()&&!row.optString("song_ref").isEmpty())
                options.put(new JSONObject(row.toString()).put("track_number",i+1));
        }
        return picker||refreshed||options.length()>1?options:new JSONArray();
    }
    void choose(int[] positions,JSONArray snapshot){chosen=positions.clone();choiceSnapshot=snapshot;}
    boolean userChose(){return chosen!=null;}
    int selectedIndex(){return chosen==null?start:chosen[0];}
    String bind(JSONArray rows)throws Exception{
        if(rows==null)return "没有可核对的歌曲列表。";
        // Do not mutate ref arrays already held by a verified receipt or a pending choice.
        refs=new JSONArray();keys=new JSONArray();
        if(chosen!=null){
            if(exactPickCount>0&&chosen.length!=exactPickCount)return "歌曲数量与原请求不符，未执行。";
            if(rows.length()!=choiceSnapshot.length())return "列表长度已变化，本次选择已失效，没有执行。";
            for(int i=0;i<rows.length();i++)if(!sameRecording(rows.getJSONObject(i),choiceSnapshot.getJSONObject(i)))
                return "列表顺序已变化，本次选择已失效，没有执行。";
            for(int i:chosen)select(rows.getJSONObject(i));
        }else if(picker){return "没有可选择的歌曲，未执行。";}
        else if(!titles.isEmpty()){
            for(String title:titles){
                JSONObject match=null;
                for(int i=0;i<rows.length();i++){
                    JSONObject row=rows.getJSONObject(i);
                    if(!matches(title,row))continue;
                    if(match!=null)return "列表中有同名歌曲，请按序号指定。";
                    match=row;
                }
                if(match==null)return "列表中没有找到《"+title+"》，未执行操作。";
                if(source==Source.QUEUE){
                    for(int i=0;i<rows.length();i++)if(rows.getJSONObject(i)==match){chosen=new int[]{i};break;}
                }
                select(match);
            }
        }else {
            if(start+count>rows.length())return "当前可核对的列表只有 "+rows.length()+" 首，未执行操作。";
            for(int i=start;i<start+count;i++){
                JSONObject row=rows.getJSONObject(i);
                if(source==Source.QUEUE&&previous!=null&&previous.source==Source.QUEUE&&
                        (i>=previous.rows.length()||!sameRecording(row,previous.rows.getJSONObject(i))))
                    return "队列顺序已变化，请重新查看列表后再选。";
                select(row);
            }
        }
        if(source==Source.QUEUE)choiceSnapshot=rows;
        return "";
    }
    private void select(JSONObject row)throws Exception{
        refs.put(row.getString("song_ref"));keys.put(row.getString("key"));
    }
    JSONArray keys(){return keys;}
    JSONObject args()throws Exception{
        if(op==Operation.TO_PLAYLIST)return new JSONObject().put("playlist",playlist).put("song_refs",refs);
        if(op==Operation.SAVE||op==Operation.PLACE)return new JSONObject().put("song_refs",refs);
        if(source==Source.QUEUE)return new JSONObject().put("action","play_at").put("index",selectedIndex());
        return new JSONObject().put("song_ref",refs.getString(0));
    }
    boolean accepts(String name,JSONObject proposed){
        if(op==Operation.CHECK||op==Operation.ASK||refs.length()==0||!writeTool().equals(name))return false;
        try{return AgentToolRegistry.canonicalArguments(args()).equals(AgentToolRegistry.canonicalArguments(proposed));}
        catch(Exception malformed){return false;}
    }
}
