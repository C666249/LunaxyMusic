package com.xingyu.music.agent;

import android.content.Context;
import com.xingyu.music.model.Song;
import org.json.*;
import java.util.*;
import java.util.concurrent.TimeUnit;

/** The transport can be wrong, overconfident, or unavailable. Exercise the real
 * scheduler/selection and receipt guards, not test substitutes for those classes. */
public final class AgentPlanner156 implements AgentRuntime.Listener {
    final Context context=new Context();
    final FakeMusicEnv env=new FakeMusicEnv();
    final AgentRuntime rt=new AgentRuntime(context,new AgentConfigStore(),new AgentToolRegistry(context,env));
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
    void turn(String goal,JSONObject...replies)throws Exception{
        status=answer=null;trace.clear();plans.clear();choice=null;
        AgentModelClient.requests.clear();AgentModelClient.scripted.clear();AgentModelClient.scripted.addAll(Arrays.asList(replies));
        rt.sendCancellable(goal,this).get(10,TimeUnit.SECONDS);
    }
    void pick(int...rows)throws Exception{
        AgentRuntime.ChoiceForm f=choice;choice=null;
        rt.choose(f,rows,this).get(10,TimeUnit.SECONDS);
    }
    static JSONObject text(String content){return new JSONObject().put("content",content);}
    static JSONObject call(String name,JSONObject args){
        return new JSONObject().put("tool_calls",new JSONArray().put(new JSONObject().put("id",UUID.randomUUID().toString()).put("type","function")
                .put("function",new JSONObject().put("name",name).put("arguments",args.toString()))));
    }
    static final String TITLE="别问很可怕",PROMISE="已收到请求，我这就为您安排《别问很可怕》。请稍等，我马上处理。";
    void catalog()throws Exception{
        String goal="把《别问很可怕》排在接下来要播的第三个位置，当前这首别动。";
        env.discoveries.add(FakeMusicEnv.song(TITLE));
        turn(goal,text(PROMISE));
        check("completed".equals(status)&&env.writes==1&&env.playbackChanges==0&&env.queue.get(3).title.equals(TITLE)&&!answer.contains("请稍等"),"false completion");
        check(trace.equals(List.of(AgentTask.QUEUE,AgentTask.LOOKUP,"add_to_queue"))&&AgentModelClient.requests.isEmpty(),"not native");
        check(!plans.isEmpty()&&!plans.toString().contains(TITLE),"no progress or leaked title");
        JSONObject done=plans.get(plans.size()-1).getJSONObject("播放队列");
        check("verified".equals(done.getString("state"))&&done.getBoolean("write"),"missing write evidence");
        turn("把《X》插到待播第三首，然后设置30分钟后暂停。");
        check("completed".equals(status)&&env.writes==2&&env.queue.get(3).title.equals("X")&&env.timer==1_800_000L,"timer continuation");
        List<String> routed=new ArrayList<>();
        for(Object item:new AgentLocalState(context).object("task").getJSONArray("receipts")){
            JSONObject receipt=(JSONObject)item;
            if("goal_loop".equals(receipt.optString("route"))&&receipt.optBoolean("verified"))routed.add(receipt.getString("name"));
        }
        check(routed.equals(List.of("add_to_queue",AgentTask.TIMER)),"shared goal loop did not execute both effects");
        turn("把《不存在的曲名》排在接下来会播放的第三个位置");
        check(!"completed".equals(status)&&env.writes==2&&env.playbackChanges==0,"invented catalog match");
        System.out.println("PASS 156 native lookup and queue readback, no switch or phantom match, optional verified timer; redacted live progress");
    }
    void disambiguate()throws Exception{
        env.discoveries.add(new Song("qq","other",TITLE,"乙","","",190000L));
        env.discoveries.add(new Song("wy","primary",TITLE,"甲","","",190000L));
        turn("把《别问很可怕》放到接下来的第三首。");
        check("waiting_confirmation".equals(status)&&choice!=null&&choice.expectedCount==1&&choice.labels.size()==2&&env.writes==0,"duplicate auto selected");
        pick(1);
        check("completed".equals(status)&&env.writes==1&&env.queue.get(3).sourceId.equals("primary"),"wrong recording");
        turn("让我从当前播放队列挑两首，加入歌单《收藏》。");
        check(choice!=null&&choice.expectedCount==2&&choice.multiple,"count not bound");
        pick(1);check(choice!=null&&choice.expectedCount==2&&env.playlistWrites==0,"wrong count committed");
        pick(4,3);check("completed".equals(status)&&env.playlistWrites==1,"corrected pick not committed");
        System.out.println("PASS 156 catalog collision → explicit recording; count mismatch is inert and offers fresh correction");
    }
    void shortOrdinal()throws Exception{
        String goal="把《别问很可怕》排在接下来要播的第三个位置，当前这首别动。";
        env.playing=env.queue.get(3);
        Song primary=new Song("wy","primary",TITLE,"J. Sheon","","",190000L);
        env.discoveries.add(primary);
        env.discoveries.add(new Song("qq","other",TITLE,"乙","","",190000L));
        List<Song> original=new ArrayList<>(env.queue);
        turn(goal);
        check(choice!=null&&choice.labels.size()==2&&env.writes==0,"choose exact recording first");
        pick(0);
        check("waiting_confirmation".equals(status)&&choice!=null&&choice.title.contains("仅有 1 首")
            &&choice.labels.get(1).contains("待播第 2 首")&&env.queue.equals(original)&&env.writes==0,
            "short queue silently substituted or lacked honest alternatives");
        pick((int[])null);
        check("cancelled".equals(status)&&env.queue.equals(original)&&env.writes==0,"cancel wrote");
        turn(goal);pick(0);
        AgentRuntime.ChoiceForm old=choice;
        pick(1);
        check("completed".equals(status)&&env.queue.get(5).key().equals(primary.key())&&env.playing==original.get(3)
            &&env.queue.subList(0,5).equals(original)&&env.writes==1&&env.playbackChanges==0
            &&answer.contains("距当前曲目 2 首")&&answer.contains("重新选择"),"approved tail differs from genuine readback");
        rt.choose(old,new int[]{0},this).get(10,TimeUnit.SECONDS);
        check("rejected".equals(status)&&env.writes==1,"replayed shorter choice wrote again");
        env.playing=env.queue.get(env.queue.size()-1);
        env.discoveries.clear();env.discoveries.add(FakeMusicEnv.song("晴天"));
        turn("把《晴天》排在接下来要播的第三个位置，当前这首别动。");
        check(choice!=null&&choice.labels.size()==1&&choice.title.contains("仅有 0 首")&&env.writes==1,"duplicated coincident next/tail");
        AgentRuntime.ChoiceForm stale=choice;
        env.playing=env.queue.get(3);
        pick(0);
        check(env.writes==1&&!rt.ownsChoice(stale)&&!"completed".equals(status),"stale alternative wrote after playhead move");
        System.out.println("PASS 157 exact short-queue phone phrase → song choice → explicit position or cancel; readback, stale and repeated selections");
    }
    void guard()throws Exception{
        for(String claim:new String[]{"已删除‘夜晚 R&B’歌单。","已删除。还有别的吗？","**已删除**","✅ 已帮你全部删除。","删除成功。",PROMISE,"我已完成设置","DONE"}){
            turn("刚才怎么样",text(claim));
            check("failed".equals(status)&&!answer.equals(claim)&&trace.isEmpty(),"zero-tool claim");
        }
        turn("你确定吗，没删除掉啊",text("已删除‘夜晚 R&B’歌单。"));
        check("failed".equals(status)&&!answer.contains("已删除")&&trace.isEmpty(),"disputed deletion leaked");
        for(String goal:List.of("我不想设置30分钟后暂停","请问30分钟后暂停可以吗？","我没说要设置30分钟后暂停","如果我设置30分钟后暂停会怎么样？")){
            turn(goal,text(PROMISE),text(PROMISE),text(PROMISE));
            check(trace.isEmpty()&&env.timer==0&&env.playbackChanges==0&&!"completed".equals(status),"unauthorized timer: "+goal);
        }
        turn("我不想设置30分钟后暂停",call(AgentTask.TIMER,new JSONObject().put("minutes",30)));
        check(env.timer==0&&!"completed".equals(status),"model injected timer after refusal");
        turn("把《X》移到队列第三首");
        check(trace.equals(List.of(AgentTask.QUEUE))&&env.writes==0&&!"completed".equals(status),"move became insert");
        turn("聊聊天",text("你好，今天过得怎么样？"));
        check("answered".equals(status)&&trace.isEmpty()&&answer.startsWith("你好"),"normal chat");
        turn("查看上次任务");check("answered".equals(status)&&trace.isEmpty(),"no-tool report");
        turn("继续上次任务");check("answered".equals(status)&&trace.isEmpty(),"nonexistent resume");
        turn("记住我晚上喜欢听舒缓的R&B。");
        turn("你印象里我平时比较爱听哪类歌？");
        check("completed".equals(status)&&answer.contains("R&B")&&trace.equals(List.of(AgentTask.TASTE,AgentTask.MEMORY)),"memory paraphrase");
        turn("我钟意怎样的曲风",text(new JSONObject().put("kind","intent").put("action","preferences").toString()));
        check("completed".equals(status)&&answer.contains("R&B")&&AgentModelClient.requests.size()==1,"model read route");
        System.out.println("PASS 156 no tools ≠ completed; promises and false claims suppressed, neutral chat retained; private preferences route");
    }
    void consent()throws Exception{
        JSONObject intent=new JSONObject().put("kind","intent").put("action","queue_insert").put("title",TITLE).put("upcoming",3);
        String goal="《别问很可怕》留给后面第三个听";
        turn(goal,text(intent.toString()));check("waiting_confirmation".equals(status)&&choice!=null&&trace.isEmpty(),"proposal auto executed");
        pick((int[])null);check("cancelled".equals(status)&&env.writes==0,"cancel executed");
        turn(goal,text(intent.put("upcoming",4).toString()));check(choice==null&&trace.isEmpty()&&!"completed".equals(status),"changed ordinal");
        turn(goal,text(intent.put("upcoming",3).put("song_ref","song_1").toString()));
        check(choice==null&&trace.isEmpty()&&env.writes==0,"extra model fields");
        intent.remove("song_ref");
        turn("别把"+goal,text(intent.toString()));check(choice==null&&env.writes==0,"negation escaped");
        System.out.println("PASS 156 intent proposal cancellation, negative, changed number and fabricated song reference remain inert");
    }
    void recovery()throws Exception{
        String goal="把队列第2首加到接下来的第三首";
        turn(goal,text(PROMISE));
        check("completed".equals(status)&&env.writes==1&&env.queue.get(3).title.equals("B")&&trace.equals(List.of(AgentTask.QUEUE,"add_to_queue")),"bound recovery");
        turn(goal,new JSONObject().put("timeout",true),call(AgentTask.QUEUE,new JSONObject()),text(PROMISE));
        check("completed".equals(status)&&env.writes==2&&trace.size()==2&&AgentModelClient.requests.size()==3,"safe provider retry");
        String multi="把播放队列第2首移动到第3首，然后设置30分钟后暂停。";
        turn(multi,text("{}"),call(AgentTask.QUEUE,new JSONObject()),call("edit_play_queue",new JSONObject().put("action","move").put("from",1).put("to",2)),text("已经全部处理好了"));
        check("completed".equals(status)&&env.writes==3&&env.timer==1_800_000L&&trace.equals(List.of(AgentTask.QUEUE,"edit_play_queue",AgentTask.TIMER)),"remaining timer not verified");
        turn("帮我把一首歌加入播放队列",text(PROMISE),text(PROMISE),text(PROMISE));
        check(AgentModelClient.requests.size()==2&&trace.isEmpty()&&!"completed".equals(status)&&env.writes==3,"no progress budget");
        System.out.println("PASS 156 deterministic missing-step recovery, provider timeout before mutation, remaining timer only, bounded unbound requests");
    }
    String visible()throws Exception{
        var field=AgentRuntime.class.getDeclaredField("displayed");field.setAccessible(true);
        var rows=((AgentSelection.Display)field.get(rt)).rows;
        String result="";
        for(int i=0;i<rows.length();i++)result+=rows.getJSONObject(i).getString("title");
        check(result.length()==5,"expected five fixture titles: "+result);
        return result;
    }
    static String ids(List<Song> songs){return String.join("",songs.stream().map(s->s.sourceId).toList());}
    void semantic()throws Exception{
        for(String item:List.of("刚才的奇数位|[1,3,5]","那组里偶数位|[2,4,6]","刚刚那组从后往前|[6,5,4,3,2,1]",
                "刚才第一首和第三首|[1,3]","倒数第二首|[5]","掐头去尾|[2,3,4,5]","第四首和第二首|[4,2]",
                "第一个和最后一个|[1,6]","倒数第八首|[]","第2首和第二首|[]")){
            String[] spec=item.split("[|]");
            check(spec[1].equals(String.valueOf(AgentSemanticPlan.coordinates(spec[0],6))),"local coordinates "+item);
        }
        String goal="刚刚那一组掐头去尾，等这首结束就按原顺序听剩下的";
        String name="propose_music_intent";
        check(((JSONObject)AgentSemanticPlan.toolChoice("https://apihub.agnes-ai.com/v1",name))
                .getJSONObject("function").getString("name").equals(name)
                &&"auto".equals(AgentSemanticPlan.toolChoice("https://example.invalid/v1",name)),"provider choice");
        turn("介绍一下节奏与布鲁斯",text("R&B"));
        check(!AgentModelClient.requests.get(0).has("tools")&&"answered".equals(status),"chat leaked tools");
        JSONObject proposal=new JSONObject().put("action","queue_next").put("positions",new JSONArray("[2,3,4]"));
        turn("给我5首R&B");turn(goal,call(name,proposal));
        check(choice!=null&&env.writes==0&&choice.title.contains("接下来播放"),"unconfirmed proposal");
        check(AgentModelClient.requests.get(0).getJSONArray("tools").length()==1
                &&!AgentModelClient.requests.get(0).toString().contains("song_ref"),"capability leak");
        pick((int[])null);check(env.writes==0,"cancelled write");
        for(JSONObject wrong:List.of(new JSONObject(proposal.toString()).put("positions",new JSONArray("[1,6]")),
                new JSONObject(proposal.toString()).put("positions",new JSONArray("[1,1]")),
                new JSONObject(proposal.toString()).put("song_refs",new JSONArray().put("song_1")),
                new JSONObject(proposal.toString()).put("action","delete_playlist"))){
            turn("给我5首R&B");turn(goal,call(name,wrong));
            check(choice==null&&env.writes==0&&env.playlistWrites==0,"escaped invalid scope");
        }
        turn("给我5首R&B");String titles=visible();
        turn(goal,call(name,new JSONObject().put("action","queue_end").put("positions",new JSONArray("[1,2,3]"))));
        check(choice!=null&&choice.title.contains("接下来播放")&&env.writes==0,"native order beats plausible wrong plan");
        pick(0);
        check(env.writes>0&&Collections.frequency(trace,"add_to_queue")==1&&ids(env.queue).equals("A"+titles.substring(1,4)+"BCDE")
                &&"completed".equals(status),"proposal exact order "+titles+" got "+ids(env.queue));
        turn("给我5首R&B");titles=visible();turn("给倒数第二首点个红心",call(name,new JSONObject().put("action","favorite")
                .put("positions",new JSONArray("[2]"))));
        check(choice!=null&&env.favoriteWrites==0,"reverse ordinal became forward write");
        pick(0);check(env.favorites.size()==1&&titles.substring(3,4).equals(ids(env.favorites)),"wrong favorite");
        turn("耳机里这会儿响的是啥",call(name,new JSONObject().put("action","now")));
        check("completed".equals(status)&&trace.equals(List.of("get_now_playing")),"semantic read");
        for(String q:List.of("此刻放的是啥歌","这会儿唱的是哪一曲","现在听的是哪首歌","音响里现在响的是什么歌？")){
            turn(q);check(trace.equals(List.of("get_now_playing"))&&AgentModelClient.requests.isEmpty()&&"completed".equals(status),"native current "+q);
        }
        check(!AgentTask.currentQuestion("现在播放列表里都有啥歌"),"queue scope");
        for(String q:List.of("看看后头排了啥","后面还会放什么歌？","接下来排了哪些歌","后面排着什么")){
            turn(q);check(trace.equals(List.of("get_play_queue"))&&AgentModelClient.requests.isEmpty()&&"completed".equals(status),"queue question "+q);
        }
        System.out.println("PASS 171 grounded semantics: cancel, invalid action/id/index, list order, favorite, now");
    }
    interface Replay{void run(AgentPlanner156 t)throws Exception;}
    public static void main(String[] args)throws Exception {
        for(Replay scenario:List.<Replay>of(AgentPlanner156::semantic,AgentPlanner156::catalog,AgentPlanner156::disambiguate,AgentPlanner156::shortOrdinal,AgentPlanner156::guard,AgentPlanner156::consent,AgentPlanner156::recovery)){
            AgentPlanner156 t=new AgentPlanner156();try{scenario.run(t);}finally{t.rt.shutdown();}
        }
    }
}
