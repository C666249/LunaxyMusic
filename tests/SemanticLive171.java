package com.xingyu.music.agent;

import android.content.Context;
import com.xingyu.music.model.Song;
import org.json.*;
import java.util.*;
import java.util.concurrent.TimeUnit;

/** The transport can be wrong, overconfident, or unavailable. Exercise the real
 * scheduler/selection and receipt guards, not test substitutes for those classes. */
public final class SemanticLive171 implements AgentRuntime.Listener {
    final Context context=new Context();
    final FakeMusicEnv env=new FakeMusicEnv();
    final AgentConfigStore config=new AgentConfigStore();
    { config.selected=new AgentConfigStore.Provider(false,"https://apihub.agnes-ai.com/v1","agnes-3.0-flash",System.getenv("AGNES_API_KEY")); }
    final AgentRuntime rt=new AgentRuntime(context,config,new AgentToolRegistry(context,env));
    final List<String> trace=new ArrayList<>();
    final List<JSONObject> plans=new ArrayList<>();
    String status,answer;
    AgentRuntime.ChoiceForm choice;
    public void onStatus(String s){}
    public void onAssistant(String s){answer=s;}
    public void onError(String s){answer=s;}
    public void onToolStart(String t,String a){trace.add(t);}
    public void onToolResult(String t,boolean ok,String r){}
    public void onTaskOutcome(String s){status=s;}
    public void onTaskProgress(String s){plans.add(new JSONObject(s));}
    public void onChoice(AgentRuntime.ChoiceForm f){choice=f;}
    void check(boolean ok,String why){if(!ok)throw new AssertionError(why+" | "+trace+" "+status+" "+answer);}
    String visible()throws Exception{
        var field=AgentRuntime.class.getDeclaredField("displayed");field.setAccessible(true);
        var rows=((AgentSelection.Display)field.get(rt)).rows;
        String result="";
        for(int i=0;i<rows.length();i++)result+=rows.getJSONObject(i).getString("title");
        check(result.length()==5,"expected five fixture titles: "+result);
        return result;
    }
    static String ids(List<Song> songs){return String.join("",songs.stream().map(s->s.sourceId).toList());}
    void send(String text)throws Exception{
        status=null;trace.clear();choice=null;
        rt.sendCancellable(text,this).get(40,TimeUnit.SECONDS);
    }
    void test(String text,String outcome,String order)throws Exception{
        String expected="";
        if(!order.isEmpty()){
            send("给我5首R&B");String list=visible();
            for(char i:order.toCharArray())expected+=list.charAt(i-'1');
        }
        send(text);
        if(choice!=null){
            check(env.writes+env.favoriteWrites+env.playbackChanges==0,"changed before confirmation");
            rt.choose(choice,new int[]{0},this).get(10,TimeUnit.SECONDS);
        }
        System.out.println("STATE "+text+" "+trace+" "+status+" queue="+ids(env.queue)+" favorites="+ids(env.favorites)+" expected="+expected);
        check("completed".equals(status),"unfinished");
        check(switch(outcome){
            case "next" -> ids(env.queue).equals("A"+expected+"BCDE");
            case "end" -> ids(env.queue).equals("ABCDE"+expected);
            case "favorite" -> ids(env.favorites).equals(expected);
            case "play" -> env.playing.sourceId.equals(expected);
            default -> trace.contains(outcome)&&env.writes+env.favoriteWrites+env.playbackChanges==0;
        },"incorrect");
    }
    public static void main(String[] args)throws Exception{
        int fail=0;
        for(String row:List.of(
            "刚刚那一组掐头去尾，等这首结束就按原顺序听剩下的|next|234",
            "刚才那组里的第四首和第二首，按我说的顺序排到队尾|end|42",
            "给倒数第二首点个红心|favorite|4",
            "刚才那组里奇数位的曲子排在这首后面|next|135",
            "刚刚的第一个和最后一个帮我收进红心|favorite|15",
            "刚才那些从后往前排在当前这首之后|next|54321",
            "现在就听刚刚那一组的倒数第二首|play|4",
            "这批里面偶数位的留在队伍最末尾|end|24",
            "耳机里这会儿响的是啥|get_now_playing|",
            "我攒过哪些自建的单子|list_playlists|",
            "看看后头排了啥|get_play_queue|",
            "这会儿唱的是哪一曲|get_now_playing|")){
            var t=new SemanticLive171();
            try{String[] input=row.split("[|]",-1);t.test(input[0],input[1],input[2]);}
            catch(Throwable e){fail++;System.out.println("FAIL "+row+" "+e.getClass().getSimpleName());}
            finally{t.rt.shutdown();}
        }
        if(fail!=0)throw new AssertionError(fail+" semantic cases failed");
    }
}
