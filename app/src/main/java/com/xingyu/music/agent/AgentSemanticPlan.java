package com.xingyu.music.agent;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/** Interpret one utterance without exposing a capability to the model.
 * The only positional namespace is the last rendered catalog in this session.
 * Reads are recompiled to a native task. A suggested effect is inert until
 * the host accepts a single-use choice showing the exact action and tracks. */
final class AgentSemanticPlan {
    static final String NAME="propose_music_intent";
    private static final List<String> READS=List.of("now","queue","playlists","favorites","search");
    private static final List<String> EFFECTS=List.of("queue_next","queue_end","favorite","play","playlist_pick");
    final AgentSelection.Display source;
    final int size;
    AgentSemanticPlan(AgentSelection.Display prior){
        source=prior!=null&&prior.source==AgentSelection.Source.RESULTS&&prior.fresh()?prior:null;
        size=source==null?0:source.rows.length();
    }
    static Object toolChoice(String url,String name)throws Exception{
        if(!"https://apihub.agnes-ai.com/v1".equalsIgnoreCase(url.replaceFirst("/+$","")))return "auto";
        return new JSONObject().put("type","function").put("function",new JSONObject().put("name",name));
    }
    static boolean musicRequest(String text){
        // Keep normal conversation and preference reflection on the history-aware
        // text path. Unbound questions can see a proposal schema, never the registry.
        return !AgentEvidence.blocked(text)&&text.length()<=300&&
                AgentEvidence.any(text,"耳机","音响","正响","在唱","响着","后头","后面排","排着","队伍","待播","接下来","排了",
                    "自建","单子","红心","喜欢的歌","收藏夹","搜一","找一","找找","搜下","曲名","歌名","哪首","哪一曲");
    }
    static boolean complex(String text){
        return AgentEvidence.any(text,"倒数","最后一","最后两","掐头","去尾","剩下的","从后","奇数","偶数","隔一首","反过来","逆序")
                ||text.matches("(?s).*第.{1,5}首.{0,12}第.{1,5}首.*");
    }
    boolean followUp(AgentTask t){
        if(size==0||t.draft!=null||t.recommendation!=null||t.queuePositionCheck||t.goal.length()>300)return false;
        if(t.selection!=null&&t.selection.op!=AgentSelection.Operation.ASK)return false;
        if(AgentEvidence.any(t.goal,"队列第","播放列表第","定时","分钟","删除","移除","新建","创建","改名","撤销","《","「"))return false;
        if(t.selection!=null&&!complex(t.goal))return false;
        return complex(t.goal)||AgentEvidence.any(t.goal,"刚才","刚刚","刚推荐","这批","那批","它们","这组","那组","这几首","上面","刚列","前面那");
    }

    String instruction(){
        return "你是音乐应用的语义解析器。只解析本轮意图，不能执行。音乐请求调用一次 "+NAME+
                "。普通聊天直接回答；拒绝、假设、冲突、缺少对象或有多步无法表达时请澄清，禁止声称已执行。"+
                "读取当前歌曲 now；队列 queue；我的歌单 playlists；查看红心 favorites；搜索 search（query 必须直接摘录原话）。"+
                (size==0?"没有已展示的候选，不可猜序号。":
                "倒数第 N 对应总数减 N 加一。点红心或收进红心就是 favorite。上轮已显示 "+size+" 首歌，序号从 1 到 "+size+"。只在明确指代这组结果时填 positions，逐项列出原序号并保持用户指定的顺序。"+
                "排到当前曲目后 queue_next；放到末尾 queue_end；红心 favorite；立即播放一首 play；加入本地歌单 playlist_pick。"+
                "先排除用户不要的歌曲，倒数按总数换算。不能把读操作当成写入。")+
                "无关字段省略，不要生成歌曲标识、确认或执行结果。";
    }

    JSONArray definitions()throws Exception{
        JSONArray allowed=new JSONArray();
        for(String item:READS)allowed.put(item);
        if(size>0)for(String item:EFFECTS)allowed.put(item);
        JSONObject fields=new JSONObject()
                .put("action",new JSONObject().put("type","string").put("enum",allowed))
                .put("query",new JSONObject().put("type","string").put("description","仅搜索时使用，按原文摘录"));
        if(size>0)fields.put("positions",new JSONObject().put("type","array")
                .put("items",new JSONObject().put("type","integer").put("minimum",1).put("maximum",size))
                .put("minItems",1).put("maxItems",Math.min(size,20)).put("uniqueItems",true));
        JSONObject schema=new JSONObject().put("type","object").put("properties",fields)
                .put("required",new JSONArray().put("action")).put("additionalProperties",false);
        return new JSONArray().put(new JSONObject().put("type","function").put("function",
                new JSONObject().put("name",NAME).put("description","只提出音乐操作方案，不授予写入权限。").put("parameters",schema)));
    }

    record Plan(AgentTask task,String caption,String detail){}
    Plan bind(String text,JSONObject args)throws Exception{
        if(AgentEvidence.blocked(text)||AgentEvidence.any(text,"不要读取","别查","禁止","假如","如果","举例","别动","不要执行","不需要","只是问","怎么操作"))return null;
        String action=args.optString("action","");
        if(READS.contains(action)){
            if(args.length()!=("search".equals(action)?2:1))return null;
            String q=args.optString("query","").trim();
            if("search".equals(action)&&(q.isEmpty()||q.length()>80||!text.contains(q)
                    ||q.matches("(?s).*[《》「」“”\\p{Cntrl}].*")))return null;
            String canonical=switch(action){
                case "now" -> "现在播放的是什么歌";
                case "queue" -> "查看播放队列";
                case "favorites" -> "查看我的收藏";
                case "playlists" -> "查看我的歌单";
                default -> "搜索歌曲《"+q+"》";
            };
            AgentTask task=new AgentTask(canonical);
            return task.hasWrites()?null:new Plan(task,"","");
        }
        if(!EFFECTS.contains(action)||args.length()!=2||source==null||!source.fresh()
                ||AgentEvidence.any(text,"不要","不许","不想","取消","吗","？","?","删除","清空","替换","移除","改名","创建","新建","定时","分钟","小时")
                ||text.startsWith("别")||text.contains("别把"))return null;
        JSONArray positions=args.optJSONArray("positions");
        if(positions==null||positions.length()==0||positions.length()>20||"play".equals(action)&&positions.length()!=1)return null;
        int[] indices=new int[positions.length()];
        Set<String> keys=new HashSet<>();
        StringBuilder detail=new StringBuilder();
        for(int i=0;i<indices.length;i++){
            Object value=positions.get(i);
            if(!(value instanceof Integer number)||number<1||number>size)return null;
            JSONObject row=source.rows.getJSONObject(indices[i]=number-1);
            String key=row.optString("key","");
            if(key.isEmpty()||row.optString("song_ref","").isEmpty()||!keys.add(key))return null;
            detail.append("\n").append(number).append(". ").append(row.optString("title"))
                    .append(" · ").append(row.optString("artist"));
        }
        AgentSelection.Operation op=switch(action){
            case "play" -> AgentSelection.Operation.PLAY;
            case "favorite" -> AgentSelection.Operation.SAVE;
            case "playlist_pick" -> AgentSelection.Operation.TO_PLAYLIST;
            default -> AgentSelection.Operation.PLACE;
        };
        String caption=switch(action){
            case "queue_next" -> "加入接下来播放";
            case "queue_end" -> "加到队尾";
            case "play" -> "立即播放";
            case "favorite" -> "加入收藏";
            default -> "选择目标歌单";
        };
        AgentSelection pick=AgentSelection.proposal(op,source,indices);
        AgentTask task=AgentTask.bound(caption,pick);
        task.state.put("proposed",true);
        return new Plan(task,caption+" · "+indices.length+" 首",detail.toString());
    }
}
