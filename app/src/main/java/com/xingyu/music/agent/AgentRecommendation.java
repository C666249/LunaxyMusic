package com.xingyu.music.agent;

import com.xingyu.music.data.DiscoveryIdentity;
import com.xingyu.music.data.MusicStyleEvidence;
import org.json.JSONArray;
import org.json.JSONObject;
import java.text.Normalizer;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A fully specified, standalone discovery request, not a playback command.
 * Match a quantity and an exact supported style (or plain songs), never a
 * convenient substring of a title, a refusal, a picker or a composite task.
 * Only native receipts can populate the numbered list for the next turn.
 */
final class AgentRecommendation {
    private static final Pattern ASK=Pattern.compile(
            "^(?:请|麻烦|可以|能不能|能否|请你|再|只|先|按我(?:最近)?(?:的)?口味){0,4}"
            +"(?:给我|为我|帮我|来|推荐|推|找|挑|选|列出|列|一下){1,5}");
    private static final Pattern AMOUNT=Pattern.compile("([0-9]{1,4}|[一二两三四五六七八九十百]{1,5}|几)首");
    private static final Pattern END=Pattern.compile(
            "(?:[,。;]?(?:但|也|只要推荐|只推荐)?(?:先)?(?:不要|别|不用|不|无需)(?:自动|直接)?(?:播放|放|收藏|(?:加入|加到)(?:播放)?队列|切歌)){0,3}"
            +"(?:就好|就行|吧|呗|可以吗|吗|呀|啦)?[!。?]?$");
    final String style;
    final int count;
    private final JSONArray rows=new JSONArray();
    private final Set<String> identities=new HashSet<>(), refs=new HashSet<>();
    private int matched, tagged;
    private String category="";
    private boolean read, lookedUp, muted;
    private AgentSelection.Display earlier;
    private int excluded;

    void continueFrom(String goal,AgentSelection.Display prior){
        if(prior==null||!prior.recommended()||!goal.replaceAll("\\s+","")
                .matches("(?:请|麻烦|帮我|给我|为我|请你){0,3}再(?:给我|帮我|为我)?(?:推|来|找|挑|选|列).*"))return;
        earlier=prior;
        prior.rememberIdentities(identities);
        excluded=identities.size();
    }
    // A mute is a deliberate boundary, not a transient empty catalog.
    AgentSelection.Display previousBatch(){return muted?null:earlier;}
    private int pool(){return Math.min(20,limit()+excluded);}

    private AgentRecommendation(String style,int count){this.style=style;this.count=count;}

    static AgentRecommendation forPicker(String style,int pool,int picks){
        if(style.isEmpty()||!MusicStyleEvidence.exactTag(style).equals(style)||pool<0||pool>20||picks<0||picks>20
                ||pool!=0&&picks>pool)throw new IllegalArgumentException("曲风或选曲数量无效");
        return new AgentRecommendation(style,pool==0&&picks>5?picks:pool);
    }

    static AgentRecommendation parse(String input){
        if(input==null||input.length()>120||!input.contains("首"))return null;
        String s=Normalizer.normalize(input,Normalizer.Form.NFKC).replaceAll("\\s+","");
        Matcher ask=ASK.matcher(s);
        if(!ask.find())return null;
        String body=END.matcher(s.substring(ask.end())).replaceFirst("");
        Matcher n=AMOUNT.matcher(body);
        if(!n.find())return null;
        int count;
        try{count="几".equals(n.group(1))?0:AgentQueuePlacement.ordinal(n.group(1));}
        catch(IllegalArgumentException malformed){return null;}
        if(count==0&&!"几".equals(n.group(1)))return null;
        String before=body.substring(0,n.start()).replaceFirst("的$","");
        String after=body.substring(n.end()).replaceFirst("^(?:的)","");
        if(!before.isEmpty()&&!after.matches("(?:歌曲|歌|音乐|曲子)?"))return null;
        String topic=before.isEmpty()?after:before;
        String style=MusicStyleEvidence.exactTag(topic);
        if(style.isEmpty()){
            String bare=topic.replaceFirst("(?:(?:风格|曲风)?的?)?(?:歌曲|歌|音乐|曲子|乐)$","");
            style=MusicStyleEvidence.exactTag(bare);
            if(style.isEmpty()&&!bare.isEmpty())return null;
        }
        // “来一首” on its own has existing playback semantics. Neither a
        // request for a specific title nor a mixed instruction may be collapsed.
        // Classify only the already validated request, without its strictly
        // negative suffix: “先不自动播放” does not confer playback permission.
        String suffix=s.substring(ask.end()+body.length());
        if(!suffix.contains("放")&&!AgentEvidence.required(s.substring(0,ask.end())+body).isEmpty())return null;
        return new AgentRecommendation(style,count);
    }
    boolean direct(){return !style.isEmpty()||count>0;}
    boolean inRange(){return count<=20;}
    boolean attempted(){return read;}
    int limit(){return count>0?count:5;}
    boolean enough(){return matched>0&&(count==0||matched>=count);}
    boolean hasRows(){return rows.length()>0;}
    boolean needsCatalog(){return read&&!muted&&!lookedUp&&!style.isEmpty()&&!enough();}
    AgentSelection.Display display(){
        var visible=new AgentSelection.Display(AgentSelection.Source.RESULTS,rows);
        visible.publishRecommendation(earlier);
        return visible;
    }

    AgentGoalLoop.Call next(String stage)throws Exception{
        if(!AgentTask.DISCOVER.equals(stage)||!inRange())return null;
        if(!read)return new AgentGoalLoop.Call(AgentTask.REC,new JSONObject()
                .put("mode",style.isEmpty()?"private":"daily").put("style",style).put("limit",pool()));
        if(needsCatalog())return new AgentGoalLoop.Call(AgentTask.LOOKUP,new JSONObject()
                .put("query",style).put("limit",Math.min(15,limit()+3)));
        return null;
    }

    String validate(String name,JSONObject args){
        if(AgentTask.REC.equals(name)&&!read&&inRange()){
            if(!direct()&&args.optString("style","").isEmpty())return "";
            if(args.optInt("limit",-1)==pool()&&style.equals(args.optString("style",""))
                    &&(style.isEmpty()?"private":"daily").equals(args.optString("mode","")))return "";
        }
        if(AgentTask.LOOKUP.equals(name)&&needsCatalog()&&style.equals(args.optString("query",""))
                &&args.optInt("limit",-1)==Math.min(15,limit()+3))return "";
        return "推荐参数与本轮指定的曲风或数量不符，未执行";
    }

    /** Do not count catalog keyword matches as genre evidence; providers often
     * return tracks whose *title* happens to contain the genre. */
    void observe(String name,JSONObject result,String avoid)throws Exception{
        boolean primary=AgentTask.REC.equals(name);
        if(primary)read=true;else lookedUp=true;
        if(!result.optBoolean("success")||!result.optBoolean("verified"))return;
        if(primary&&result.optBoolean("feedback_excluded_category")){
            // The preference gate did run, but discovery did not. Neither a green
            // result nor a red provider failure describes a deliberate local mute.
            muted=true;
            result.put("status","not_executed").put("success",false).put("verified",false)
                    .put("goal_satisfied",false).put("error","可在「推荐偏好」里调整后再试。");
            return;
        }
        JSONArray candidates=result.optJSONArray("tracks");
        JSONArray accepted=new JSONArray();
        if(candidates!=null)for(int i=0;i<candidates.length()&&rows.length()<limit();i++){
            JSONObject song=candidates.optJSONObject(i);
            if(song==null)continue;
            String ref=song.optString("song_ref",""),title=song.optString("title","").trim(),artist=song.optString("artist","").trim();
            String key=DiscoveryIdentity.key(title,artist);
            if(title.isEmpty()||artist.isEmpty()||"未知歌曲".equals(title)||"未知歌手".equals(artist)
                    ||ref.isEmpty()||song.optString("key","").isEmpty()||refs.contains(ref)||identities.contains(key)
                    ||!avoid.isEmpty()&&artist.toLowerCase(Locale.ROOT).contains(avoid))continue;
            if(primary){
                if(song.has("catalog_category"))category=song.getString("catalog_category");
                else tagged++;
            }
            identities.add(key);refs.add(ref);rows.put(song);accepted.put(song);
        }
        if(primary){
            matched=rows.length();
            result.put("style_tag_count",style.isEmpty()?0:tagged).put("playlist_category_count",matched-tagged);
        }
        result.put("tracks",accepted).put("matched",accepted.length())
                .put("source",!primary?"catalog_keyword":style.isEmpty()?"personalized":
                        matched>0&&tagged==0?"playlist_category":matched>tagged?"tag_and_category":"style_tag")
                .put("goal_satisfied",enough());
        if(count>0)result.put("requested",count);
    }

    String render(){
        if(muted)return "已按偏好避开 "+style+"，本次没有请求曲库。";
        String label=style.isEmpty()?"推荐":style;
        StringBuilder out=new StringBuilder();
        if(enough())out.append(label).append(" · ").append(matched).append(" 首");
        else if(matched>0)out.append(label).append(" 只匹配到 ").append(matched).append(" 首，不足 ").append(count).append(" 首。");
        else if(style.isEmpty())out.append("这次没找到可核对的推荐歌曲。");
        else out.append("这次没找到带有 ").append(style).append(" 标签或分类依据的歌曲。");
        if(!style.isEmpty()&&tagged>0)out.append("（曲风标签 ").append(tagged).append(" 首）");
        for(int i=0;i<rows.length();i++){
            if(i==tagged&&matched>tagged)out.append("\n以下来自网易云「").append(category).append("」分类歌单，非逐曲鉴定：");
            if(i==matched)out.append("\n\n以下仅为曲库关键词匹配，曲风未核实：");
            JSONObject row=rows.optJSONObject(i);
            out.append("\n").append(i+1).append(". **").append(row.optString("title")).append("** — ").append(row.optString("artist"));
        }
        return out.toString();
    }
}
