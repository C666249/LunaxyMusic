package com.xingyu.music.agent;

import com.xingyu.music.data.MusicStyleEvidence;
import org.json.JSONArray;
import org.json.JSONObject;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import static com.xingyu.music.agent.AgentEvidence.any;

/**
 * A proposal-only inference lane. There are no native business tools, IDs,
 * prior messages, library data or write capabilities in the model request.
 * The model decides whether this is a user-picked transfer and assigns roles
 * to quantities. The host checks facts, then asks for actual track selections.
 */
final class AgentPlaylistPlanner {
    static final String TOOL="propose_playlist_pick", CHECKPOINT="playlist_plan_v1";
    private static final String PROMPT="你是选歌意图规划器，不是播放器。仅当本轮明确要看曲风候选、由用户亲自选曲、把所选歌曲加入已有歌单"
            +"（可以另要求定时暂停）时，调用一次 propose_playlist_pick。只读问题、否定、代选、新建、其他动作或不明确时返回「需澄清」。"
            +"语序不限。先区分推荐多少和用户自己选多少，再从 selection 枚举选择最符合原意的完整方案。只指定候选总数时用户任选。"
            +"看数词前是谁在做动作：‘我自己挑六首’是‘我选6首’；‘先列六首供我挑’是‘你推荐6首，我任选’，不要混淆。"
            +"歌单名内的时间、数字、曲风不是指令。只返回 selection 和 minutes。禁止输出歌曲、ID、写入动作或成功声明。";
    private static final Pattern AMOUNT=Pattern.compile("(?<![0-9.零〇一二两三四五六七八九十百])(几|[0-9]{1,3}|[零〇一二两三四五六七八九十百]{1,6})首");
    private static final Pattern DURATION=Pattern.compile("(?<![0-9.零〇一二两三四五六七八九十百])(?:(?:[0-9]{1,3}|[零〇一二两三四五六七八九十百]{1,6})(?:分钟|个半小时|个?小时)|半个?小时)");
    private static final String INVALID="不能安全对应本轮选曲要求，未更改歌单或定时。请确认候选范围、歌单和时长。";
    private final String goal,name,source,style;
    private final int minutes,explicitPool;
    private final List<Integer> counts;
    private final AgentPlaylistDraft fallback;
    final String blocked;
    private AgentPlaylistPlanner(String goal,String name,String source,String style,int minutes,int explicitPool,List<Integer> counts,
                                 AgentPlaylistDraft fallback,boolean unsafe){
        this.goal=goal;this.name=name;this.source=source;this.style=style;this.minutes=minutes;this.explicitPool=explicitPool;
        this.counts=counts;this.fallback=fallback;blocked=unsafe?INVALID:null;
    }

    /** Coarse routing only. No fixed order or whole-sentence template. A source
     * or type conflict is a stop, never a reason to enable generic writes. */
    private static boolean picker(String text){
        return any(text,"挑","选","勾","圈","中意","筛");
    }
    static AgentPlaylistPlanner inspect(AgentTask original){
        String goal=original.goal;
        if(goal.length()>512||!goal.contains("歌单")||original.draft!=null&&!original.draft.contextualPool())return null;
        // Existing native routes already have an explicit source and a
        // validated selection. Do not rescope them as a new catalog task.
        if(original.selection!=null&&original.selection.op==AgentSelection.Operation.TO_PLAYLIST)return null;
        Matcher literal=AgentPlaylistDraft.LITERAL.matcher(goal);
        boolean named=literal.find();
        // With no trustworthy literal, a fresh, explicit destination choice
        // is mandatory after track selection, even for a single local list.
        String name=named?literal.group().substring(1,literal.group().length()-1).trim():"";
        String source=named?goal.substring(0,literal.start())+" "+goal.substring(literal.end()):goal;
        String q=Normalizer.normalize(source,Normalizer.Form.NFKC).replaceAll("\\s+","");
        // A read mentioning N tracks is not a transfer. Never ask the
        // provider for a transfer proposal just because it sees a number.
        if(!q.contains("歌单")||!picker(q))return null;
        String style=MusicStyleEvidence.mentionedStyle(source);
        boolean transfer=any(q,"加","收","进","入","放","留","存","添","归","塞","装","挪");
        if(!transfer&&!any(q,"定时","暂停","分钟","小时"))return null;
        // Strip only explicit prohibitions on creation/playback, never a
        // negation of the proposed add, picker or timer.
        String effects=AgentPlaylistDraft.RESTRICTION.matcher(q).replaceAll("").replace("停止播放","暂停");
        boolean unsafe=!transfer||style.isEmpty()||named&&(literal.find()||name.isEmpty())||name.length()>64||name.matches("(?s).*[\\p{Cntrl}《》「」“”\"].*")
                ||AgentEvidence.blocked(effects)||any(effects,"不","别","无需","禁止","假设","比如","举例","如果","怎么","如何","?","吗","是否",
                        "播放","切歌","收藏","队列","待播","上次","刚才","另一个","删除","移除","改名","重排","创建","新建","取消","清空","清除",
                        "有没有","让你","由你","你选","代选","点赞","《","》","「","」","“","”","\"");
        Matcher durations=DURATION.matcher(effects);
        int minutes=0;
        if(durations.find()){
            minutes=AgentTask.minutes(effects);
            unsafe|=minutes<1||minutes>720||durations.find()||!AgentEvidence.positiveTimer(effects)
                    ||!any(effects,"暂停","定时","停播","停止","关掉","关闭");
        }else unsafe|=any(effects,"分钟","小时","定时","暂停","停播");
        List<Integer> counts=new ArrayList<>();
        // A number attached to the candidate *noun* is already typed, not
        // interchangeable with a pick quota. Keep all other roles with the model.
        int explicitPool=-1,explicitPick=-1,mentions=0,previous=0;
        boolean pickQuota=false;
        Matcher n=AMOUNT.matcher(effects);
        while(n.find()){
            int amount;
            boolean unspecified="几".equals(n.group(1));
            try{amount=unspecified?0:AgentQueuePlacement.ordinal(n.group(1));}catch(IllegalArgumentException invalid){amount=-1;}
            if(amount<1&&!unspecified||amount>20||++mentions>2){unsafe=true;break;}
            // Preserve unspecified candidate pools (“几首…做备选”) as a
            // distinct quantity slot. Never let a later quota overwrite it.
            String phrase=effects.substring(n.end()).split("[,。;首]",2)[0];
            if(any(phrase,"候选","备选")){
                unsafe|=explicitPool!=-1;
                explicitPool=amount;
            }
            // The noun “候选” is not a verb. An explicit pick quota is
            // evidence about the *role* of a quantity, not just its value.
            String before=effects.substring(previous,n.start());
            int boundary=Math.max(before.lastIndexOf(','),Math.max(before.lastIndexOf('。'),before.lastIndexOf(';')));
            if(!unspecified&&before.substring(boundary+1).matches(".*(?:挑|勾|圈|选|筛)(?:出|中|的|定|上|好|取|中的|出来)?$"))pickQuota=true;
            if(picker(before.substring(boundary+1).replace("候选","").replace("备选",""))){
                unsafe|=explicitPick!=-1&&explicitPick!=amount;
                explicitPick=amount;
            }
            previous=n.end();
            if(!unspecified)counts.add(amount);
        }
        // In “我圈三首” the only amount modifies a pick verb. Leaving
        // the pool unspecified rules out “offer three, pick any”.
        if(counts.size()==1&&explicitPool<0&&pickQuota)explicitPool=0;
        if(counts.size()==2){
            // Keep the expressed roles, not min/max. “Offer two; I pick
            // three” must be clarified, never rewritten as pick two of three.
            int first=counts.get(0),second=counts.get(1);
            if(first!=second&&explicitPool<1&&explicitPick<1)unsafe=true;
            if(explicitPick==second||explicitPool==first)Collections.swap(counts,0,1);
            unsafe|=counts.get(0)>counts.get(1)||(explicitPick>=0&&counts.get(0)!=explicitPick)
                    ||(explicitPool>=0&&counts.get(1)!=explicitPool);
        }
        return new AgentPlaylistPlanner(goal,name,source,style,minutes,explicitPool,counts,original.draft,unsafe);
    }

    /** Untrusted models choose roles, not identifiers or writable values.
     * Quantities in the utterance form a multiset. Once the model identifies
     * the requested selection size, the remaining amount is the pool size.
     * Never ask a small model to echo the title, infer an ID, or invent a
     * default count for “几首”. Advertised domains are enforced again below. */
    private record Selection(int pool,int pick){
        String label(){
            if(pool==0)return pick==0?"数量不限":"我选"+pick+"首";
            return "你推荐"+pool+"首"+(pick==0?"，我任选":"，我选"+pick+"首");
        }
    }
    private List<Selection> choices(){
        if(fallback!=null)return List.of(new Selection(fallback.discovery.count,fallback.count));
        if(counts.isEmpty())return List.of(new Selection(0,0));
        int n=counts.get(0);
        if(counts.size()==1&&explicitPool==0)return List.of(new Selection(0,n));
        if(counts.size()==1)return explicitPool>0?List.of(new Selection(n,0)):List.of(new Selection(0,n),new Selection(n,0));
        return List.of(new Selection(counts.get(1),n));
    }
    private Selection match(JSONObject args){
        for(Selection option:choices())if(option.label().equals(args.optString("selection")))return option;
        return null;
    }
    private JSONArray options(){
        JSONArray roles=new JSONArray();
        for(Selection option:choices())roles.put(option.label());
        return roles;
    }
    private JSONObject schema()throws Exception{
        JSONObject properties=new JSONObject()
                .put("selection",new JSONObject().put("type","string").put("enum",options())
                        .put("description","从用户视角区分动作主体：“我”是选歌者，“你”是推荐者。选择原文中数词对应的主体和动作。"))
                .put("minutes",new JSONObject().put("type","integer").put("enum",new JSONArray().put(minutes))
                        .put("description","加歌后要求多少分钟自动暂停，没要求填0"));
        return new JSONObject().put("type","object").put("properties",properties)
                .put("required",new JSONArray().put("selection").put("minutes")).put("additionalProperties",false);
    }
    private static JSONObject tool(JSONObject schema)throws Exception{
        JSONObject fn=new JSONObject().put("name",TOOL).put("description","只提议曲库推荐、用户选歌、加入已有歌单及可选定时。不会执行。")
                .put("parameters",schema);
        return new JSONObject().put("type","function").put("function",fn);
    }
    private String mismatch(JSONObject args){
        if(args.optInt("minutes")!=minutes)return "minutes 与原文要求不符，未要求定时则填0";
        if(match(args)==null)return "selection 只能从原文可用方案中选择："+options();
        return null;
    }

    private AgentTask bind(AgentTask original,JSONObject args,JSONObject trace)throws Exception{
        if(blocked!=null||AgentToolRegistry.validateArguments(schema(),args)!=null||mismatch(args)!=null)
            throw new IllegalStateException("历史选歌方案与原始请求不符，没有继续操作。");
        Selection choice=match(args);
        AgentPlaylistDraft draft=AgentPlaylistDraft.fromProposal(name,style,source,choice.pool(),choice.pick(),minutes);
        AgentTask task=new AgentTask(goal,draft);
        task.state.put("id",original.state.getString("id")).put(CHECKPOINT,args).put("planner",trace);
        return task;
    }
    static AgentTask restore(AgentTask original,JSONObject prior)throws Exception{
        AgentPlaylistPlanner request=inspect(original);
        if(request==null)throw new IllegalStateException("无法重建原选歌目标，未重新写入。");
        return request.bind(original,prior.getJSONObject(CHECKPOINT),prior.getJSONObject("planner"));
    }

    interface Guard { void check() throws Exception; }
    private static AgentTask stop(AgentTask task,JSONObject trace,String reason)throws Exception{
        if(!trace.has("state"))trace.put("state","clarification");
        task.failed="unavailable".equals(trace.optString("state"));
        task.awaiting=!task.failed;
        task.state.put("plan_stopped",true).put("planner",trace).put("reason",reason).put("resumable",false);
        return task;
    }

    // Never persist provider bodies, URLs, credentials or arbitrary exception messages.
    static String diagnostic(Exception failure){
        String reason=String.valueOf(failure.getMessage());
        Matcher status=Pattern.compile(" HTTP ([1-5][0-9]{2}) ").matcher(reason);
        if(status.find())return "HTTP "+status.group(1);
        if(failure instanceof java.net.UnknownHostException)return "DNS 解析失败";
        if(failure instanceof javax.net.ssl.SSLException)return "TLS 连接失败";
        if(failure instanceof java.net.SocketTimeoutException||reason.contains("响应超时"))return "模型响应超时";
        if(failure instanceof java.net.ConnectException)return "无法连接模型服务";
        Matcher wire=Pattern.compile("协议无效（([A-Z_]{2,32})）").matcher(reason);
        if(wire.find())return "工具协议 "+wire.group(1);
        if(failure instanceof java.io.IOException)return "网络读写失败";
        return "未取得有效回包";
    }

    /** One proposal, at most one corrections-only turn with its paired call
     * result. Never retry hidden tools, invalid envelopes or an outage. */
    AgentTask resolve(AgentTask original,AgentConfigStore.Provider provider,AgentModelClient client,
                      AgentRuntime.Listener listener,Guard guard)throws Exception{
        JSONObject trace=new JSONObject().put("route","proposal_only").put("attempts",0);
        if(blocked!=null)return stop(original,trace,blocked);
        if(provider.apiKey().trim().isEmpty()){
            if(fallback!=null)return original;
            return stop(original,trace,"这条选歌请求需要配置模型才能理解，未修改歌单或定时。");
        }
        // Some providers treat schema enums as hints. Mirror the host-validated
        // alternatives in the instruction, without including any track or playlist ID.
        String contract="本轮 selection 的全部合法值为 "+options()+"。minutes 只能填整数 "+minutes+
                "。供我筛、我勾上的、我来圈选均表示用户亲选。仅指定候选数时，用户任选。"+
                "确认语义符合时，调用一次 propose_playlist_pick，逐字复制枚举（含中文逗号），不要省略 minutes。";
        JSONArray messages=new JSONArray().put(new JSONObject().put("role","system").put("content",PROMPT+contract))
                .put(new JSONObject().put("role","user").put("content",goal));
        JSONObject schema=schema();
        JSONObject request=new JSONObject().put("model",provider.model()).put("messages",messages)
                .put("tools",new JSONArray().put(tool(schema))).put("tool_choice",AgentSemanticPlan.toolChoice(provider.baseUrl(),TOOL))
                .put("temperature",0).put("max_tokens",320);
        client.allowRetry(false);
        String lastId="";
        for(int round=1;round<=2;round++){
            guard.check();
            if(listener!=null)listener.onStatus(round==1?"正在理解选歌范围、目标和定时":"正在核对原文，纠正选歌方案");
            JSONObject message;
            trace.put("attempts",round);
            try{
                message=client.complete(provider,request,18000).getJSONArray("choices").getJSONObject(0).getJSONObject("message");
            }catch(InterruptedException interrupted){throw interrupted;}
            catch(Exception unavailable){
                guard.check();
                String detail=diagnostic(unavailable);
                trace.put("state","unavailable").put("diagnostic",detail);
                return stop(original,trace,"没拿到完整的选歌方案（"+detail+"），未修改歌单或定时。请检查模型连接后重试。");
            }
            guard.check();
            JSONArray calls=message.optJSONArray("tool_calls");
            if(calls==null||calls.length()!=1)break;
            JSONObject call=calls.getJSONObject(0),fn=call.getJSONObject("function");
            String id=call.getString("id");
            if(!TOOL.equals(fn.optString("name"))||id.equals(lastId)||fn.getString("arguments").length()>1024)break;
            lastId=id;
            JSONObject args=new JSONObject(fn.getString("arguments"));
            boolean shape=AgentToolRegistry.validateArguments(schema,args)==null;
            String issue=shape?mismatch(args):"字段或类型不符合选歌提案协议";
            if(listener!=null)listener.onToolStart(TOOL,shape&&issue==null?args.toString():"{}");
            JSONObject result=new JSONObject().put("proposal_only",true).put("executed",false)
                    .put("success",issue==null).put("verified",issue==null)
                    .put("accepted",issue==null).put("status",issue==null?"accepted":"not_executed");
            if(issue!=null)result.put("error",issue);
            if(listener!=null)listener.onToolResult(TOOL,issue==null,result.toString());
            guard.check();
            if(issue==null)return bind(original,args,trace.put("state","validated"));
            if(!shape||round==2||client.requests()>=2)break;
            messages.put(message).put(new JSONObject().put("role","tool").put("tool_call_id",id)
                    .put("content",result.put("instruction","请只修正原方案，重新调用一次。").toString()));
        }
        return stop(original,trace.put("state","rejected"),INVALID);
    }
}
