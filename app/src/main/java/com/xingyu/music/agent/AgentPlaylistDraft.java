package com.xingyu.music.agent;

import org.json.JSONArray;
import org.json.JSONObject;

import com.xingyu.music.model.ImportedPlaylist;
import com.xingyu.music.model.Song;
import java.util.List;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.xingyu.music.agent.AgentEvidence.any;

/**
 * One user-scoped playlist goal. A themed picker can ensure a writable local
 * object and the membership of its chosen recordings. A literal empty/new-only
 * request never authorizes reuse. No provider text or old tap supplies an ID.
 */
final class AgentPlaylistDraft {
    static final String CREATE="create_playlist", ADD="add_songs_to_playlist", GET="get_playlist";
    static final String CHECK="核对歌单内容";
    private static final Pattern COMMAND=Pattern.compile(
            "^(?:(?:请|麻烦|帮我|给我|为我|替我|我想|我要|立即|现在|先|只|一下)\\s*){0,4}"
            +"(?:必须|另外|另|重新|再)?\\s*(?:创建|新建|建立|建|制作|做|生成)(?:一下)?\\s*(?:[一1]?[个张份组])?\\s*(.+?)(?:吧|一下)?[。!！]?$");
    private static final Pattern NAMING=Pattern.compile("^(?:名为|名字叫|叫做?|取名为?|命名为|名称为|叫作)\\s*(.+)$");
    private static final Pattern QUOTED=Pattern.compile("^(?:《([^《》]+)》|「([^「」]+)」|“([^“”]+)”|\"([^\"]+)\")$");
    private static final Pattern COUNT=Pattern.compile("(?:包含|含有|有|含)?([0-9]{1,3}|[一二两三四五六七八九十百]{1,5})\\s*首(?:歌曲|歌)?(?:的)?");
    private static final Pattern EMPTY_MARK=Pattern.compile("(?:^|的|[》」”]\\s*|\\s+)空(?:白)?$");
    private static final Pattern EMPTY_END=Pattern.compile("[,， ]*(?:先|暂时)?(?:不|别|不要|不用|无需)(?:添加|加|放入|加入|放)(?:任何)?(?:歌曲|歌|音乐)$");
    // Recommendation source, selection and destination are distinct slots. A
    // quoted name is never a search query. Match complete clauses only: an
    // extra positive instruction may not disappear behind a negative suffix.
    static final Pattern LITERAL=Pattern.compile("《[^《》]+》|「[^「」]+」|“[^“”]+”|\"[^\"]+\"");
    private static final String SEP="[,。;]?";
    // Detect the request broadly for the no-write fallback, but validate the
    // *whole* referent before binding it. It is not safe to strip arbitrary
    // words between "让我" and "选": they can name a different source.
    private static final String ACTOR="(?:让我|给我|由我|我来|供我|我(?=自己|亲自|从|在))";
    private static final String PICK="(?:点选|选择|挑选|挑|选)";
    private static final Pattern USER_PICKS=Pattern.compile(ACTOR+"[^,。;@]{0,24}?"+PICK);
    private static final String TRACK_SET="(?:这(?:些|几首))?(?:候选|(?:你)?推荐(?:的|结果)?)?(?:歌曲|歌|曲目)?";
    private static final String CURRENT_POOL="(?:(?:从|在)?(?:其中|这里|里面)|(?:从|在)"+TRACK_SET+"(?:中|里面|里))";
    private static final String PICK_CURRENT=ACTOR+"(?:(?:自己|亲自)?(?<pool>"+CURRENT_POOL+"))?(?:自己|亲自)?(?:来)?"+PICK;
    private static final String N="(?:[0-9]{1,3}|[零〇一二两三四五六七八九十百]{1,6})";
    private static final String DESTINATION="(?:加入|添加到|加到|加进|放进|放到|存到)(?:我的)?(?:已有的?|本地)?(?:歌单@?|@(?:的)?歌单)(?<tail>.*)$";
    private static final Pattern PICK_TO=Pattern.compile(
            "^(?<source>[^,。;]{1,56}?)"+SEP+PICK_CURRENT+"(?:一下|几首|歌曲|喜欢的|(?<amount>"+N+")首(?:歌曲|歌)?)?"+SEP
            +"(?:(?:等我|我)?(?:选完|选好|挑好|点选)(?:之)?后"+SEP+"|然后|再)?"
            +"(?:再)?(?:(?:把|将)?(?:我)?(?:选中|挑中|选好|选|挑)(?:的)(?:歌曲|歌|曲目|那些|几首)?)?"
            +DESTINATION);
    // A request to pick N recordings is NOT "recommend N": the candidate
    // budget and exact approved membership count are independent constraints.
    private static final Pattern PICK_N=Pattern.compile(
            "^(?:请|麻烦)?(?:帮我|给我|让我|我来|由我)?(?:挑选|选择|选|挑)(?<amount>"+N+")首(?<source>[^,。;]{1,36}?)"
            +SEP+"(?:再|然后)?"+DESTINATION);
    private static final Pattern SHORT_SCENE=Pattern.compile(
            "(?<=首)(夜晚|晚上|睡前|夜间|深夜|清晨|早晨|通勤|运动|学习|专注|放松)(?:听)?(?:的)?");
    // A complete positive duration clause is parsed outside names, and only
    // after a fully grounded picker + transfer. No model-derived timer amount.
    private static final Pattern SLEEP=Pattern.compile(
            "(?:(?:然后|接着|并且|再|并|最后|加完后|完成后)(?:再)?)?(?:帮我|给我)?(?:设置|设定|设|开)?(?:一个|个)?"
            +"("+N+"分钟|"+N+"个?小时(?:"+N+"分钟)?|"+N+"个半小时|半个?小时)"
            +"(?:后(?:自动)?(?:暂停(?:播放|音乐)?|停止播放)|(?:的)?(?:睡眠定时器?|定时关闭|定时暂停))");
    static final Pattern RESTRICTION=Pattern.compile(
            "(?:(?:如果|若)?(?:已经有|已有|有)(?:同名)?歌单"+SEP+"(?:就|则)?)?(?:直接)?(?:复用|使用|用)(?:已有|现有|原来|同名)(?:的)?(?:歌单)?"
            +"|(?:也|并|先)?(?:不要|不用|无需|别|禁止|不)(?:再|自动|重复)?(?:新建|创建|建|播放|切歌)(?:歌单)?");
    private static final Pattern SCENE=Pattern.compile("(?:适合|适宜)([一-龥]{1,8})听的");
    static final String BIND="核对已有歌单";
    final AgentRecommendation discovery;
    private final Set<String> scene;
    final String name;
    final boolean themed;
    final int count, timerMinutes;
    private final LinkedHashMap<String,JSONObject> candidates=new LinkedHashMap<>();
    private final Set<String> sources=new LinkedHashSet<>();
    private JSONArray approved;
    private String targetId="",targetName="",before="",after="";
    private boolean reused,newOnly,choosingTarget;
    private boolean contextualPool,modelProposal;
    private AgentResultPlaylist resultSource;
    private AgentSelection.Display snapshot;
    boolean fromResults(){return resultSource!=null;}
    static AgentPlaylistDraft fromResults(AgentResultPlaylist request,AgentSelection.Display prior)throws Exception{
        AgentPlaylistDraft draft=new AgentPlaylistDraft(request.name(),true,0);
        draft.resultSource=request;
        draft.snapshot=request.source(prior);
        return draft;
    }
    /** Resolve every recording before creating anything. Never silently shrink
     * the displayed set after expiry, a ref eviction or a duplicate key. */
    boolean prepareResults(AgentToolRegistry tools)throws Exception{
        JSONArray rows=resultSource.rows(snapshot);
        if(rows==null)return false;
        collect(rows);
        if(candidates.size()!=rows.length())return false;
        int[] selectedRows=new int[rows.length()];
        for(int i=0;i<rows.length();i++)selectedRows[i]=i;
        approve(selectedRows,tools);
        preview(tools);
        return true;
    }
    boolean noDestination(){return fromResults()&&resultSource.existing()&&targets.isEmpty();}
    AgentPlaylistDraft proposeCreation()throws Exception{
        if(!noDestination())throw new IllegalStateException("已有可选目标");
        return fromResults(new AgentResultPlaylist(unnamed()?"Agent推荐":name,resultSource.scope(),false,true),snapshot);
    }
    boolean needsDestination(){
        choosingTarget=fromResults()&&!targets.isEmpty()&&(unnamed()||!resultSource.existing()||targets.size()>1);
        return choosingTarget;
    }
    String destinationTitle(){
        if(unnamed())return "将这 "+picked.size()+" 首加入哪个歌单？";
        return resultSource.existing()?"选择要加入的同名歌单":"已有同名歌单，要把这 "+picked.size()+" 首加入其中吗？";
    }
    boolean freshResults(){return !fromResults()||snapshot!=null&&snapshot.fresh();}
    boolean suggestedName(){return fromResults()&&resultSource.suggested();}
    String suggestion(){return "新建《"+name+"》并添加这 "+picked.size()+" 首歌";}
    boolean contextualPool(){return contextualPool;}

    /** A proposed plan never owns a native ID. BIND is existing-only, and
     * approve() still requires a fresh user tap on real catalog candidates. */
    static AgentPlaylistDraft fromProposal(String name,String style,String source,int pool,int picks,int minutes){
        AgentPlaylistDraft result=new AgentPlaylistDraft(name,true,picks,
                AgentRecommendation.forPicker(style,pool,picks),AgentMusicMemory.facets(source),minutes>0?minutes:-1);
        result.modelProposal=true;
        return result;
    }
    private int added,requested,finalCount;
    private List<ImportedPlaylist> targets=new ArrayList<>();
    private List<Song> picked=new ArrayList<>();
    private long importedAt;

    private AgentPlaylistDraft(String name,boolean themed,int count){
        this(name,themed,count,null,java.util.Collections.emptySet(),-1);
    }
    private AgentPlaylistDraft(String name,boolean themed,int count,AgentRecommendation discovery,Set<String> scene,int timerMinutes){
        this.timerMinutes=timerMinutes;
        this.name=name;this.themed=themed;this.count=count;this.discovery=discovery;this.scene=scene;
    }
    boolean unnamed(){return name.isEmpty()&&(discovery!=null||fromResults()&&resultSource.existing());}
    boolean timed(){return timerMinutes>0;}
    String targetStep(){return discovery!=null||fromResults()&&resultSource.existing()?BIND:CREATE;}

    // When another recommendation/selection phrasing falls outside the native
    // route, the generic model must not replace a required user decision.
    static boolean unresolvedChoice(String input){
        if(!input.contains("歌单"))return false;
        String text=LITERAL.matcher(input).replaceAll("@").replaceAll("\\s+","");
        if(text.equals("@"))text=input;
        return text.contains("歌单")&&(USER_PICKS.matcher(text).find()||
                text.matches(".*(?:挑选|选择|选|挑)"+N+"首.*"))&&any(text,"加入","加到","添加","加进","放进","放到","存到");
    }

    /** Existing-list transfers grant no creation right, even when users
     * qualify "use the existing one" with a conditional. Keep spaces in IDs. */
    private static AgentPlaylistDraft transfer(String input){
        if(input.contains("@"))return null;
        Matcher literal=LITERAL.matcher(input);
        String name="",masked=input;
        if(literal.find()){
            name=literal.group().substring(1,literal.group().length()-1).trim();
            masked=input.substring(0,literal.start())+"@"+input.substring(literal.end());
            if(name.isEmpty()||name.length()>64||name.matches("(?s).*[\\p{Cntrl}《》「」“”\"].*")||literal.find())return null;
        }
        String raw=java.text.Normalizer.normalize(masked,java.text.Normalizer.Form.NFKC).replaceAll("\\s+","");
        if(AgentEvidence.blocked(raw)||any(raw,"?","怎么","如何","能否","能不能","比如","假设"))return null;
        Matcher route=PICK_TO.matcher(raw);
        boolean compact=!route.matches();
        if(compact){
            route=PICK_N.matcher(raw);
            if(!route.matches())return null;
        }
        String amount=route.group("amount"),source=route.group("source");
        int picks=0,minutes=-1;
        if(amount!=null){
            try{picks=AgentQueuePlacement.ordinal(amount);}catch(IllegalArgumentException bad){return null;}
            if(picks<1||picks>20)return null;
        }
        String tail=route.group("tail").replaceFirst("[。!]$","");
        if(tail.contains("@")||source.contains("@"))return null;
        Matcher clause=RESTRICTION.matcher(tail),sleep=SLEEP.matcher(tail);
        for(int at=0;at<tail.length();){
            if(",。;".indexOf(tail.charAt(at))>=0)at++;
            if(clause.region(at,tail.length()).lookingAt()){at=clause.end();continue;}
            if(minutes!=-1||!sleep.region(at,tail.length()).lookingAt())return null;
            minutes=AgentTask.minutes(sleep.group(1));
            if(minutes<1||minutes>720)return null;
            at=sleep.end();
        }
        // Preserve previous selection semantics for untimed shorthand.
        if(minutes<0&&(compact||name.isEmpty()))return null;
        if(compact)source="推荐"+(picks<=5?"几":Integer.toString(picks))+"首"+source;
        Set<String> scene=java.util.Collections.emptySet();
        Matcher shortScene=SHORT_SCENE.matcher(source);
        if(shortScene.find()){
            scene=AgentMusicMemory.facets(shortScene.group(1));
            source=shortScene.replaceFirst("");
        }
        Matcher qualifier=SCENE.matcher(source);
        if(qualifier.find()){
            String subject=qualifier.group(1);
            scene=AgentMusicMemory.facets(subject);
            if(scene.isEmpty()||any(subject,"不","别","禁止","删除","移除","加入","播放","而非"))return null;
            source=qualifier.replaceFirst("");
        }
        AgentRecommendation discovery=AgentRecommendation.parse(source);
        if(discovery==null||!discovery.inRange())return null;
        if(picks>discovery.limit())return null;
        AgentPlaylistDraft result=new AgentPlaylistDraft(name,true,picks,discovery,scene,minutes);
        result.contextualPool=!compact&&route.group("pool")!=null;
        return result;
    }

    /** Match a whole affirmative creation request, never a quoted example,
     * existing-list edit, question, or one convenient half of a mixed request. */
    static AgentPlaylistDraft parse(String input) {
        if(input==null||input.length()>160||!input.contains("歌单"))return null;
        String text=input.trim();
        AgentPlaylistDraft transfer=transfer(text);
        if(transfer!=null)return transfer;
        String clean=text.replaceFirst("[，, ]*(?:不要|别|不|禁止)(?:复用|使用|用|改动|修改)(?:已有|现有|原来|原有|旧|同名)(?:的)?(?:歌单)?[。！!]?$","");
        Matcher cmd=COMMAND.matcher(clean);
        if(!cmd.matches())return null;
        String body=cmd.group(1).trim().replaceFirst("[,， ]*(?:不用|不要|不|别)(?:自动|立即)?播放$","");
        Matcher emptyEnd=EMPTY_END.matcher(body);
        boolean empty=emptyEnd.find();
        if(empty)body=body.substring(0,emptyEnd.start()).trim();
        if(body.indexOf("歌单")!=body.lastIndexOf("歌单"))return null;
        boolean named;
        if(body.endsWith("歌单")){
            body=body.substring(0,body.length()-2).trim();
            // “夜空歌单” is a theme, not an instruction to drop 空.
            if(EMPTY_MARK.matcher(body).find()){
                body=body.replaceFirst("空(?:白)?$","").trim();empty=true;
            }
            body=body.replaceFirst("的$","").trim();
            named=false;
        }else{
            if(body.startsWith("空歌单")||body.startsWith("空白歌单")){
                empty=true;body=body.substring(body.indexOf("歌单"));
            }
            if(!body.startsWith("歌单"))return null;
            String suffix=body.substring(2);
            body=suffix.replaceFirst("^[，,：: ]+","").trim();
            if(!body.startsWith("《")&&!body.startsWith("「")&&!body.startsWith("“")&&!body.startsWith("\"")
                    &&!NAMING.matcher(body).matches()&&!suffix.matches("^[：:].+"))return null;
            named=true;
        }
        Matcher naming=NAMING.matcher(body);
        if(naming.matches()){named=true;body=naming.group(1).trim();}
        Matcher quoted=QUOTED.matcher(body);
        if(quoted.matches()){
            named=true;
            for(int i=1;i<=quoted.groupCount();i++)if(quoted.group(i)!=null)body=quoted.group(i).trim();
        }else if(body.matches(".*[《》「」“”\"，,。；;！？?!：:].*")||AgentEvidence.blocked(body)
                ||any(body,"不想","不要","禁止","别给","先别","暂不","先不","不需要","如果","哪种","什么","是否","怎么","如何","吗","了吗","举例",
                    "然后","并且","同时","再把","再将","再给","再加","再设","并加","并设","并播","播放","暂停","定时","队列","待播",
                    "添加","加入","删除","移除","排序","改名","清空","收藏","之前","刚才","上面","这几首","那几首","这些歌","那些歌"))return null;
        int count=0;
        if(!empty&&!named){
            Matcher n=COUNT.matcher(body);
            if(n.find()){
                try{count=AgentQueuePlacement.ordinal(n.group(1));}
                catch(IllegalArgumentException bad){return null;}
                if(count<1||count>20)return null;
                body=(body.substring(0,n.start())+body.substring(n.end())).trim();
                if(body.contains("首"))return null;
            }
        }
        if(body.length()>64||body.matches(".*[\\p{Cntrl}].*")||body.contains("歌单"))return null;
        if(body.isEmpty()||any(body,"就好","就行")||body.matches("我的|本地|叫|名为|新的?|一个|一份|这个|那个|空白?"))
            return new AgentPlaylistDraft("",false,0);
        AgentPlaylistDraft result=new AgentPlaylistDraft(body,!empty&&!named,count);
        result.newOnly=!clean.equals(text)||text.matches("^(?:请|麻烦|帮我|给我|为我|替我|我想|我要|现在|立即|先|一下|\\s)*(?:只|必须|另外|另|重新|再)\\s*(?:创建|新建|建立|建|制作|做|生成).*");
        return result;
    }

    String brief(){
        return themed?"只为《"+name+"》查找真实曲库候选。调用一次 search_music_catalog（query 用主题或其中的曲风）或"
                +" get_personalized_recommendations（style 用原文曲风）。不要代替用户选歌；应用在用户确认选曲后核对本地目标，仅加入缺少的歌曲并回读。"
                :"只调用 create_playlist，name 必须与用户指定的《"+name+"》完全相同。不要加歌。";
    }
    boolean approved(){return approved!=null&&approved.length()>0;}
    private int candidateCount(){return discovery!=null?Math.max(discovery.count,count):count;}
    boolean enough(){return candidates.size()>=Math.max(candidateCount(),1);}
    String id(){return targetId;}
    String boundName(){return targetName;}
    String before(){return before;}
    boolean reused(){return reused;}
    boolean alreadyPresent(){return reused&&requested>0&&added==0;}
    boolean choosingTarget(){return choosingTarget;}
    long generation(){return importedAt;}
    String title(){
        String goal=unnamed()?"选歌后指定本地歌单":baseTitle();
        return timed()?goal+" · "+timerMinutes+" 分钟后暂停":goal;
    }
    private String baseTitle(){
        if(!themed)return "确认新建空歌单";
        if(modelProposal){
            String scope=count==0?"任选后加入":"选好后加入";
            return targets.size()>1?"选歌后确认加入哪个《"+name+"》":scope+"已有《"+name+"》";
        }
        if(targets.size()>1)return "选择歌曲，再选同名歌单";
        if(!targets.isEmpty())return "选择歌曲，加入已有《"+name+"》";
        return "选择歌曲，新建《"+name+"》";
    }
    void preview(AgentToolRegistry tools){
        if(themed&&!newOnly)targets=tools.draftTargets(name);
        if(unnamed()&&!fromResults()&&targets.isEmpty())throw new IllegalArgumentException("还没有可添加的本地歌单，未写入或设置定时。");
        if(discovery!=null&&targets.isEmpty())
            throw new IllegalArgumentException("没找到本地歌单《"+name+"》，未新建或添加歌曲。请核对歌单名。");
    }
    JSONArray targetOptions()throws Exception{
        JSONArray options=new JSONArray();
        for(int i=0;i<targets.size();i++){
            ImportedPlaylist p=targets.get(i);
            String first=p.songs.isEmpty()?"": " · "+p.songs.get(0).title;
            options.put(new JSONObject().put("label",p.name+" · 本地 · "+p.songs.size()+" 首"+first+" · 第 "+(i+1)+" 个"));
        }
        return options;
    }
    private static boolean same(ImportedPlaylist a,ImportedPlaylist b)throws Exception{
        return a.id.equals(b.id)&&a.importedAt==b.importedAt&&a.name.equals(b.name)&&a.source.equals(b.source)
                &&AgentToolRegistry.sequenceDigest(a.songs).equals(AgentToolRegistry.sequenceDigest(b.songs));
    }
    /** Compare the list behind the picker to current storage. Never turn a
     * disappeared target into a fresh create, or silently adopt a replacement. */
    boolean bind(AgentToolRegistry tools,int choice)throws Exception{
        if(!themed)return true;
        if(!freshResults())throw new IllegalArgumentException("原歌曲列表已过期，请重新查看。");
        if(!approved())throw new IllegalStateException("尚未选择歌曲");
        List<ImportedPlaylist> live=newOnly?new ArrayList<>():tools.draftTargets(name);
        boolean stable=targets.size()==live.size();
        for(int i=0;stable&&i<live.size();i++)stable=same(targets.get(i),live.get(i));
        if(fromResults()&&!stable)throw new IllegalArgumentException("目标歌单已变化，请重新确认，未写入。");
        if(live.isEmpty()&&(discovery!=null||fromResults()&&resultSource.existing()||!stable))throw new IllegalArgumentException("原歌单已变化或删除，未另建或写入");
        targets=live;
        if(!stable||(unnamed()||live.size()>1)&&choice<0){
            choosingTarget=true;
            return false;
        }
        choosingTarget=false;
        List<Song> old=new ArrayList<>();
        if(!live.isEmpty()){
            ImportedPlaylist chosen=live.get(choice<0?0:choice);
            targetId=chosen.id;targetName=chosen.name;importedAt=chosen.importedAt;
            reused=true;old=chosen.songs;
        }
        LinkedHashMap<String,Song> present=new LinkedHashMap<>();
        for(Song s:old)if(s==null||present.put(s.key(),s)!=null)
            throw new IllegalArgumentException("歌单含重复或不完整录音，请先核对");
        JSONArray missing=new JSONArray();
        List<Song> expected=new ArrayList<>();
        for(int i=0;i<picked.size();i++){
            Song track=picked.get(i),existing=present.get(track.key());
            if(existing==null){missing.put(approved.get(i));expected.add(track);}
            else if(!AgentToolRegistry.sameRecording(track,existing))
                throw new IllegalArgumentException("歌单有同名的其他录音，无法按原曲目准确写入");
        }
        requested=picked.size();added=missing.length();approved=missing;
        expected.addAll(old);finalCount=expected.size();
        before=AgentToolRegistry.sequenceDigest(old);
        after=AgentToolRegistry.sequenceDigest(expected);
        return true;
    }
    String insufficient(){
        if(discovery!=null){
            String reason=candidates.isEmpty()?"本次没有找到可核对的"+discovery.style+"候选歌曲":
                    "只找到 "+candidates.size()+" 首可核对的候选歌曲，不足 "+candidateCount()+" 首";
            return reason+(unnamed()?"，没有修改歌单。":"，未修改《"+name+"》。");
        }
        return "曲库中可供核对的候选有 "+candidates.size()+" 首"+(count>0?"，不足 "+count+" 首":"")+"，没有创建歌单。可以换个曲风或歌手再试。";
    }

    private static String key(String tool,String query){return tool+":"+AgentMusicMemory.normalize(query);}
    String validate(String tool,JSONObject args){
        if(AgentTask.LOOKUP.equals(tool)||AgentTask.REC.equals(tool)){
            if(discovery!=null)return discovery.validate(tool,args);
            String raw=args.optString(AgentTask.LOOKUP.equals(tool)?"query":"style","").trim();
            String query=AgentMusicMemory.normalize(raw);
            String topic=AgentMusicMemory.normalize(name),genre=AgentMusicMemory.normalize(style());
            // One shared scene word is not enough to authorize a different
            // genre. The query must be grounded in the user's subject.
            if(!themed||query.isEmpty()||raw.length()>80||
                    !(topic.equals(query)||genre.equals(query)||query.length()>1&&topic.contains(query)
                      &&(genre.equals(topic)||AgentMusicMemory.facets(raw).contains(genre))))
                return "候选检索必须限定在用户指定的歌单主题或曲风内";
            if(sources.size()>=2||enough()||!sources.add(key(tool,raw)))return "候选检索已完成或达到本次检索上限";
        }else if(CREATE.equals(tool)){
            if(!CREATE.equals(targetStep())||name.isEmpty()||!name.equals(args.optString("name"))||!targetId.isEmpty()||themed&&!approved())
                return "未确认创建该歌单，或名称与本轮要求不符";
        }else if(GET.equals(tool)||ADD.equals(tool)){
            if(targetId.isEmpty()||!targetId.equals(args.optString("playlist")))return "只能读取或修改本轮已核对的歌单 ID";
            if(ADD.equals(tool)&&(!themed||!approved()||args.has("song_queries")||!approved.toString().equals(String.valueOf(args.optJSONArray("song_refs")))))
                return "仅允许添加用户刚刚选中的真实录音";
        }
        return "";
    }

    /** At most two reads including the provider's own calls. A stalled provider
     * can cost a read, never a write. No assistant text is used as a query. */
    String nextLookup(){
        if(enough()||sources.size()>=2)return "";
        if(!sources.contains(key(AgentTask.LOOKUP,name)))return AgentTask.LOOKUP;
        return sources.contains(key(AgentTask.REC,style()))?"":AgentTask.REC;
    }
    private String style(){
        Set<String> facets=AgentMusicMemory.facets(name);
        for(String item:facets)if(java.util.Arrays.asList("r&b","爵士","摇滚","说唱","古典","电子","民谣").contains(item))return item;
        return name;
    }
    JSONObject query(String tool)throws Exception{
        int limit=Math.max(10,count);
        return AgentTask.REC.equals(tool)?new JSONObject().put("mode","private").put("style",style()).put("limit",limit)
                :new JSONObject().put("query",name).put("limit",Math.min(limit,15));
    }
    void collect(JSONArray tracks)throws Exception{
        if(tracks==null)return;
        for(int i=0;i<tracks.length()&&candidates.size()<20;i++){
            JSONObject song=tracks.optJSONObject(i);
            if(song==null||song.optString("title","").trim().isEmpty()||song.optString("song_ref","").isEmpty())continue;
            String key=song.optString("key","");
            if(key.isEmpty()||candidates.containsKey(key))continue;
            JSONObject item=new JSONObject(song.toString()).put("track_number",candidates.size()+1);
            if(discovery!=null&&item.has("catalog_category"))
                item.put("label","第 "+(candidates.size()+1)+" 首 · "+item.optString("title")+" · "+item.optString("artist")
                        +" · "+item.getString("catalog_category")+" 分类歌单");
            candidates.put(key,item);
        }
    }
    JSONArray options()throws Exception{
        if(!themed)return new JSONArray().put(new JSONObject().put("label","创建《"+name+"》 · 暂不添加歌曲"));
        return new JSONArray(candidates.values());
    }
    void approve(int[] selected,AgentToolRegistry tools)throws Exception{
        if(!themed)return;
        if(!enough()||selected.length==0||count>0&&count!=selected.length)throw new IllegalArgumentException("请核对选择数量");
        JSONArray rows=options(),picked=new JSONArray();
        for(int index:selected)picked.put(rows.getJSONObject(index).getString("song_ref"));
        this.picked=tools.approvedRecordings(picked);
        for(int i=0;i<selected.length;i++)
            if(!this.picked.get(i).key().equals(rows.getJSONObject(selected[i]).getString("key")))
                throw new IllegalArgumentException("选曲引用发生变化");
        approved=picked;
    }
    JSONObject addArguments()throws Exception{
        return new JSONObject().put("playlist",targetId).put("song_refs",new JSONArray(approved.toString()));
    }
    AgentGoalLoop.Call next(String stage)throws Exception{
        if(AgentTask.LOOKUP_TRACK.equals(stage)){
            // Never treat keyword-only catalog matches as genre evidence.
            if(discovery!=null)return discovery.attempted()?null:discovery.next(AgentTask.DISCOVER);
            String read=nextLookup();
            return read.isEmpty()?null:new AgentGoalLoop.Call(read,query(read));
        }
        if(CREATE.equals(stage)&&!reused)return new AgentGoalLoop.Call(CREATE,new JSONObject().put("name",name));
        if(ADD.equals(stage))return new AgentGoalLoop.Call(ADD,addArguments());
        if(CHECK.equals(stage)||targetStep().equals(stage))
            return new AgentGoalLoop.Call(GET,new JSONObject().put("playlist",targetId));
        return null;
    }
    /** Only non-executable evidence is persisted. No old song_ref or authorization
     * is used to write after a restart. A completed add may still be audited. */
    JSONObject proof()throws Exception{
        return new JSONObject().put("id",targetId).put("name",targetName).put("at",importedAt)
                .put("before",before).put("after",after).put("size",finalCount)
                .put("reused",reused).put("requested",requested).put("added",added);
    }
    void restoreReadOnly(JSONObject proof)throws Exception{
        if(proof==null||proof.getString("name").isEmpty()||!unnamed()&&!name.equalsIgnoreCase(proof.getString("name"))
                ||proof.getString("id").isEmpty()
                ||proof.getString("after").length()!=64)throw new IllegalArgumentException("原歌单缺少可核对的身份和曲序");
        targetId=proof.getString("id");targetName=proof.getString("name");importedAt=proof.getLong("at");
        before=proof.getString("before");after=proof.getString("after");finalCount=proof.getInt("size");
        reused=proof.getBoolean("reused");requested=proof.getInt("requested");added=proof.getInt("added");
    }
    JSONObject verify(String tool,JSONObject result,boolean ensuring)throws Exception{
        if(!result.optBoolean("success")||!result.optBoolean("verified"))return result;
        if(AgentTask.LOOKUP.equals(tool)||AgentTask.REC.equals(tool)){
            JSONArray rows=result.optJSONArray("tracks");
            if(discovery!=null&&rows!=null){
                // Time-of-day is a soft metadata preference, never an audio claim.
                // Promote actual title/album matches; preserve source order on ties.
                if(!scene.isEmpty()){
                    JSONArray preferred=new JSONArray();
                    for(int i=0;i<rows.length();i++){
                        JSONObject r=rows.getJSONObject(i);
                        if(!java.util.Collections.disjoint(scene,AgentMusicMemory.facets(r.optString("title")+" "+r.optString("album"))))
                            preferred.put(r);
                    }
                    collect(preferred);
                }
                collect(rows);
                if(!enough())return result.put("success",false).put("verified",false).put("error",insufficient());
                result.put("tracks",options());
            }else collect(rows);
            return result;
        }
        if(AgentTask.TIMER.equals(tool))return result;
        JSONObject list=result.optJSONObject("playlist");
        if(list==null||!(unnamed()?targetName:name).equalsIgnoreCase(list.optString("name"))||!"local".equals(list.optString("source")))
            return unverified("歌单名称或来源未核实");
        String id=list.optString("playlist_id","");
        long stamp=result.optLong("created_at",-1);
        int size=list.optInt("track_count",-1);
        if(CREATE.equals(tool)){
            if(id.isEmpty()||stamp<0||size!=0||!name.equals(list.optString("name")))return unverified("未核对到唯一的新建本地歌单");
            targetId=id;targetName=name;importedAt=stamp;
            if(!themed)before=after=AgentToolRegistry.sequenceDigest(new ArrayList<>());
        }else{
            if(!id.equals(targetId)||!targetName.equals(list.optString("name")))return unverified("歌单标识或名称已变化，请核对");
            if(ADD.equals(tool)){
                if(size!=finalCount||result.optInt("added_count",-1)!=added)return unverified("写入数量与选曲不一致");
                result.put("already_present_count",requested-added);
            }else if(GET.equals(tool)){
                if(stamp!=importedAt||!(ensuring?before:after).equals(result.optString("order_digest"))
                        ||size!=(ensuring?finalCount-added:finalCount))return unverified("回读歌曲或次序与选择不一致，请检查歌单");
                if(ensuring)result.put("reused",true).put("changed",false)
                        .put("already_present_count",requested-added).put("all_present",alreadyPresent());
            }
        }
        return result;
    }
    private static JSONObject unverified(String why)throws Exception{
        return new JSONObject().put("success",false).put("verified",false).put("status","unconfirmed").put("error",why);
    }
}
