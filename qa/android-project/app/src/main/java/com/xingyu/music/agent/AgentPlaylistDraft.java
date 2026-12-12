package com.xingyu.music.agent;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.xingyu.music.agent.AgentEvidence.any;

/**
 * One NEW playlist. The name comes from the current user, recordings from read
 * receipts, selection from a one-use native form and destination from the NEW
 * store identity. No one source can supply the others. Never restore these
 * transient capabilities from a history bubble, a model reply or a checkpoint.
 */
final class AgentPlaylistDraft {
    static final String CREATE="create_playlist", ADD="add_songs_to_playlist", GET="get_playlist";
    static final String CHECK="核对新歌单内容";
    private static final Pattern COMMAND=Pattern.compile(
            "^(?:(?:请|麻烦|帮我|给我|为我|替我|我想|我要|立即|现在|先|只|一下)\\s*){0,4}"
            +"(?:创建|新建|建立|建|制作|做|生成)(?:一下)?\\s*(?:[一1]?[个张份组])?\\s*(.+?)(?:吧|一下)?[。!！]?$");
    private static final Pattern NAMING=Pattern.compile("^(?:名为|名字叫|叫做?|取名为?|命名为|名称为|叫作)\\s*(.+)$");
    private static final Pattern QUOTED=Pattern.compile("^(?:《([^《》]+)》|「([^「」]+)」|“([^“”]+)”|\"([^\"]+)\")$");
    private static final Pattern COUNT=Pattern.compile("(?:包含|含有|有|含)?([0-9]{1,3}|[一二两三四五六七八九十百]{1,5})\\s*首(?:歌曲|歌)?(?:的)?");
    private static final Pattern EMPTY_MARK=Pattern.compile("(?:^|的|[》」”]\\s*|\\s+)空(?:白)?$");
    private static final Pattern EMPTY_END=Pattern.compile("[,， ]*(?:先|暂时)?(?:不|别|不要|不用|无需)(?:添加|加|放入|加入|放)(?:任何)?(?:歌曲|歌|音乐)$");
    final String name;
    final boolean themed;
    final int count;
    private final LinkedHashMap<String,JSONObject> candidates=new LinkedHashMap<>();
    private final Set<String> sources=new LinkedHashSet<>();
    private JSONArray approved;
    private String createdId="";
    private long importedAt;

    private AgentPlaylistDraft(String name,boolean themed,int count){
        this.name=name;this.themed=themed;this.count=count;
    }

    /** Match a whole affirmative creation request, never a quoted example,
     * existing-list edit, question, or one convenient half of a mixed request. */
    static AgentPlaylistDraft parse(String input) {
        if(input==null||input.length()>160||!input.contains("歌单"))return null;
        Matcher cmd=COMMAND.matcher(input.trim());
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
        return new AgentPlaylistDraft(body,!empty&&!named,count);
    }

    String brief(){
        return themed?"只为《"+name+"》查找真实曲库候选。调用一次 search_music_catalog（query 用主题或其中的曲风）或"
                +" get_personalized_recommendations（style 用原文曲风）。不要代替用户选歌；应用在用户确认选曲后创建、写入并回读。"
                :"只调用 create_playlist，name 必须与用户指定的《"+name+"》完全相同。不要加歌。";
    }
    boolean approved(){return approved!=null&&approved.length()>0;}
    boolean enough(){return candidates.size()>=Math.max(count,1);}
    String id(){return createdId;}
    long generation(){return importedAt;}
    String title(){return themed?"选择歌曲，新建《"+name+"》":"确认新建空歌单";}
    String insufficient(){
        return "曲库中可供核对的候选有 "+candidates.size()+" 首"+(count>0?"，不足 "+count+" 首":"")+"，没有创建歌单。可以换个曲风或歌手再试。";
    }

    private static String key(String tool,String query){return tool+":"+AgentMusicMemory.normalize(query);}
    String validate(String tool,JSONObject args){
        if(AgentTask.LOOKUP.equals(tool)||AgentTask.REC.equals(tool)){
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
            if(name.isEmpty()||!name.equals(args.optString("name"))||!createdId.isEmpty()||themed&&!approved())
                return "未确认创建该歌单，或名称与本轮要求不符";
        }else if(GET.equals(tool)||ADD.equals(tool)){
            if(createdId.isEmpty()||!createdId.equals(args.optString("playlist")))return "只能使用刚创建的歌单 ID";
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
            candidates.put(key,new JSONObject(song.toString()).put("track_number",candidates.size()+1));
        }
    }
    JSONArray options()throws Exception{
        if(!themed)return new JSONArray().put(new JSONObject().put("label","创建《"+name+"》 · 暂不添加歌曲"));
        return new JSONArray(candidates.values());
    }
    void approve(int[] selected)throws Exception{
        if(!themed)return;
        if(!enough()||selected.length==0||count>0&&count!=selected.length)throw new IllegalArgumentException("请核对选择数量");
        JSONArray rows=options(),picked=new JSONArray();
        for(int index:selected)picked.put(rows.getJSONObject(index).getString("song_ref"));
        approved=picked;
    }
    JSONObject addArguments()throws Exception{
        return new JSONObject().put("playlist",createdId).put("song_refs",new JSONArray(approved.toString()));
    }
    JSONObject verify(String tool,JSONObject result)throws Exception{
        if(!result.optBoolean("success")||!result.optBoolean("verified"))return result;
        if(AgentTask.LOOKUP.equals(tool)||AgentTask.REC.equals(tool)){
            collect(result.optJSONArray("tracks"));
            return result;
        }
        JSONObject list=result.optJSONObject("playlist");
        if(list==null||!name.equals(list.optString("name"))||!"local".equals(list.optString("source")))
            return unverified("新歌单名称或来源未核实");
        String id=list.optString("playlist_id","");
        long stamp=result.optLong("created_at",-1);
        int size=list.optInt("track_count",-1);
        if(CREATE.equals(tool)){
            if(id.isEmpty()||stamp<0||size!=0)return unverified("未核对到唯一的新建本地歌单");
            createdId=id;importedAt=stamp;
        }else{
            if(!id.equals(createdId)||size!=(themed?approved.length():0))return unverified("歌单或歌曲数量已变化，请核对");
            if(ADD.equals(tool)&&result.optInt("added_count",-1)!=size)return unverified("写入数量与选曲不一致");
            if(GET.equals(tool)){
                JSONArray tracks=list.optJSONArray("tracks");
                if(tracks==null||tracks.length()!=size)return unverified("未读取到完整的新歌单");
                for(int i=0;i<size;i++)if(!approved.getString(i).equals(tracks.getJSONObject(i).optString("song_ref")))
                    return unverified("回读歌曲或次序与选择不一致，请检查新歌单");
            }
        }
        return result;
    }
    private static JSONObject unverified(String why)throws Exception{
        return new JSONObject().put("success",false).put("verified",false).put("status","unconfirmed").put("error",why);
    }
}
