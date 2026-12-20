package com.xingyu.music.qa;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ListView;
import android.widget.TextView;

import com.xingyu.music.MainActivity;
import com.xingyu.music.agent.AgentConfigStore;
import com.xingyu.music.agent.AgentEnvironment;
import com.xingyu.music.agent.AgentRuntime;
import com.xingyu.music.agent.AgentToolRegistry;
import com.xingyu.music.data.LibraryStore;
import com.xingyu.music.model.ImportedPlaylist;
import com.xingyu.music.model.Song;
import com.xingyu.music.ui.AgentPanel;

import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONObject;
import org.json.JSONArray;

/** Real Android composer, LibraryStore and PlaybackService. The catalog, model HTTPS
 * response and one disconnection are injected. Run on a disposable AVD. */
public final class V162LoopInstrumentation extends Instrumentation {
    private static final String NAME="夜晚 R&B";
    private static final String PHONE="推荐几首适合夜晚听的 R&B，让我从中选 3 首。选完后加到已有的《夜晚 R&B》歌单，再设置 30 分钟后暂停。不要重复创建歌单，也别切歌。";
    private static final String NOVEL="让已有歌单《夜晚 R&B》添点 R&B，先推五首作备选，我自己勾三首放进去，再定时十五分钟后暂停。";
    private static final String ASK="推荐几首适合夜晚听的 R&B，让我点选三首。选完后，把选中的歌加到「"+NAME
            +"」歌单。如果已有同名歌单，就用已有的，不要重复创建，也不要播放。再设 30 分钟后暂停。";
    private MainActivity main;
    private AgentPanel panel;
    private AgentRuntime runtime;
    private boolean isolated,semantic;
    private volatile boolean disconnected;
    private volatile int recommendations,adds,timers,proposals;
    private final StringBuilder report=new StringBuilder();
    @Override public void onCreate(Bundle args){
        super.onCreate(args);
        isolated=args!=null&&"1".equals(args.getString("isolated_emulator"));
        semantic=args!=null&&"1".equals(args.getString("semantic_planner"));
        start();
    }
    @Override public void onStart(){
        Bundle result=new Bundle();
        try {
            if(!isolated||!(Build.HARDWARE.contains("ranchu")||Build.HARDWARE.contains("goldfish")
                    ||Build.FINGERPRINT.contains("generic")))throw new AssertionError("Disposable emulator only");
            Context context=getTargetContext();
            context.getSharedPreferences("lunaxy_onboarding",Context.MODE_PRIVATE).edit()
                    .putBoolean("first_run_guide_v1_done",true).commit();
            com.xingyu.music.data.PlaybackSessionStore session=new com.xingyu.music.data.PlaybackSessionStore(context);
            if(new java.io.File(context.getCacheDir(),"qa-provider").isFile())
                check(session.save(List.of(track("base"),track("tail")),0,500,123000,true),"paused seed");
            ActivityMonitor monitor=addMonitor(MainActivity.class.getName(),null,false);
            context.startActivity(new Intent(context,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            main=(MainActivity)waitForMonitorWithTimeout(monitor,60000);
            if(main==null)throw new AssertionError("Activity not started");
            await(()->read(main,"agentRuntime")!=null&&Boolean.TRUE.equals(read(main,"startupComplete"))
                    &&main.agentPlaybackState().optBoolean("connected"));
            ui(()->{
                Method open=MainActivity.class.getDeclaredMethod("showAgentPanel");
                open.setAccessible(true);open.invoke(main);
                panel=(AgentPanel)read(main,"agentPanel");
                main.agentCreatePlaylist(NAME);
                main.agentAddSongsToPlaylist(list().id,List.of(track("A")));
                return null;
            });
            String originalId=list().id;
            JSONObject before=main.agentPlaybackState();
            check(before.getLong("sleep_timer_remaining_ms")==0L,"no previous timer");
            java.io.File credential=new java.io.File(context.getCacheDir(),"qa-provider");
            if(credential.isFile()){
                String testKey;
                try(java.io.FileInputStream input=new java.io.FileInputStream(credential)){
                    byte[] buf=new byte[512];
                    testKey=new String(buf,0,input.read(buf),java.nio.charset.StandardCharsets.UTF_8).trim();
                }finally{credential.delete();}
                AgentConfigStore config=(AgentConfigStore)read(main,"agentConfig");
                check(config.saveProvider(false,"https://apihub.agnes-ai.com/v1","agnes-3.0-flash",testKey),"official provider configured");
                installRuntime();
                ask(PHONE);
                try{
                    await(()->read(panel,"choicePanel")!=null||"failed".equals(task().optString("phase")));
                    if("failed".equals(task().optString("phase")))throw new AssertionError("proposal");
                    waitForPicker();
                }catch(AssertionError timeout){
                    throw new AssertionError("Agnes failed at "+task().optJSONObject("planner")+" phase="+task().optString("phase"));
                }
                check("validated".equals(task().getJSONObject("planner").getString("state"))&&
                      task().getJSONObject("playlist_plan_v1").getInt("minutes")==30&&adds==0&&timers==0,
                      "Agnes native structured call before any write");
                select(2);select(0);select(1);confirm();waitDone();
                check("done".equals(task().optString("phase"))&&samePlaylist(originalId)&&timerIs(30)&&adds==1&&timers==1,
                      "Agnes selection and timer readback");
                Bundle proof=new Bundle();proof.putString("stream","PASS live Agnes native call, playlist order and timer\n");sendStatus(1,proof);
                runtime.shutdown();
                ui(()->{
                    AgentRuntime real=new AgentRuntime(main,config,new AgentToolRegistry(main,main));
                    Field f=MainActivity.class.getDeclaredField("agentRuntime");f.setAccessible(true);f.set(main,real);
                    return null;
                });
                ask("给我 5 首 R&B");waitDone();
                List<String> expected=new java.util.ArrayList<>();
                Object real=read(main,"agentRuntime");
                Object list=read(real,"displayed");
                if(list==null)throw new AssertionError("No online recommendations: "+task().optString("phase"));
                JSONArray rows=(JSONArray)read(list,"rows");
                for(int i=0;i<rows.length();i++)expected.add(rows.getJSONObject(i).getString("key"));
                check(expected.size()==5,"five online recommendations");
                ask("把这五首加入接下来播放的歌单");waitDone();
                List<Song> queue=main.agentQueueSnapshot();
                check(queue.size()==7&&"done".equals(task().optString("phase")),"online count");
                for(int i=0;i<5;i++){
                    check(expected.get(i).equals(queue.get(i+1).key())&&expected.get(i).equals(session.load().queue.get(i+1).key()),"online order "+i);
                }
                check(queue.get(0).key().equals(track("base").key())&&queue.get(6).key().equals(track("tail").key())&&
                     !main.agentPlaybackState().optBoolean("playing")&&samePlaylist(originalId),"no unintended changes");
                ask("刚刚那一组掐头去尾，等这首结束就按原顺序听剩下的");waitForPicker();
                check(main.agentQueueSnapshot().get(1).key().equals(expected.get(0)),"semantic proposal is inert");
                ui(()->{
                    ListView rowsView=(ListView)find((View)read(panel,"choicePanel"),v->v instanceof ListView);
                    check(rowsView!=null&&rowsView.getCount()==1&&rowsView.performItemClick(rowsView.getChildAt(0),0,rowsView.getItemIdAtPosition(0)),"scope confirmation");
                    return null;
                });
                confirm();waitDone();
                check("done".equals(task().optString("phase")),"subset completed "+task().optString("phase"));
                for(int i=0;i<3;i++){
                    int onDisk=expected.indexOf(session.load().queue.get(i+1).key());
                    int inPlayer=expected.indexOf(main.agentQueueSnapshot().get(i+1).key());
                    check(onDisk==i+1&&inPlayer==i+1,"middle row expected="+(i+2)+" disk="+(onDisk+1)+" player="+(inPlayer+1));
                }
                check("done".equals(task().optString("phase")),"semantic done");
                for(String spec:List.of("刚才那组里奇数位的曲子排在这首后面|135","刚才那些从后往前排在当前这首之后|54321","刚才那组里的第四首和第二首，按我说的顺序排到队尾|42")){
                    String[] test=spec.split("[|]");
                    List<Song> queueBefore=main.agentQueueSnapshot();
                    ask(test[0]);waitForPicker();
                    for(int i=0;i<queueBefore.size();i++)check(queueBefore.get(i).key().equals(main.agentQueueSnapshot().get(i).key()),"inert "+i);
                    ui(()->{
                        ListView v=(ListView)find((View)read(panel,"choicePanel"),w->w instanceof ListView);
                        check(v!=null&&v.getCount()==1&&v.performItemClick(v.getChildAt(0),0,v.getItemIdAtPosition(0)),"approve");
                        return null;
                    });
                    confirm();waitDone();
                    int start=test[0].endsWith("队尾")?7-test[1].length():1;
                    check("done".equals(task().optString("phase"))&&main.agentQueueSnapshot().size()==7,"unique queue");
                    for(int i=0;i<test[1].length();i++){
                        String key=expected.get(test[1].charAt(i)-'1');
                        check(key.equals(session.load().queue.get(start+i).key())&&key.equals(main.agentQueueSnapshot().get(start+i).key()),"exact position "+test[0]);
                    }
                    proof.putString("stream","PASS "+test[0]+" "+test[1]+"\n");sendStatus(1,proof);
                }
                for(String spec:List.of("这会儿唱的是哪一曲|读取播放状态","我攒过哪些自建的单子|查询歌单","看看后头排了啥|核对播放队列")){
                    String[] test=spec.split("[|]");
                    ask(test[0]);waitDone();
                    check("done".equals(task().optString("phase"))&&task().toString().contains(test[1]),"right read "+test[0]);
                    proof.putString("stream","PASS "+test[0]+" "+test[1]+"\n");sendStatus(1,proof);
                }
                check(!main.agentPlaybackState().optBoolean("playing")&&samePlaylist(originalId)&&main.agentQueueSnapshot().size()==7,"unrelated state unchanged");
                result.putString("stream","PASS live Agnes native call, playlist order and timer; five online recommendations in exact live and persisted order; free-form subset validated after confirmation");
                finish(Activity.RESULT_OK,result);
                return;
            }
            if(semantic)injectProposalHttps();
            installRuntime();
            disconnected=true;
            ask(semantic?PHONE:ASK);
            waitForPicker();
            if(semantic)check(proposals==1&&"validated".equals(task().getJSONObject("planner").getString("state"))
                    &&task().getJSONObject("playlist_plan_v1").getInt("minutes")==30,"semantic handset proposal via isolated native call");
            check(adds==0&&timers==0&&recommendations==1&&list().songs.size()==1,"picker precedes writes");
            select(2);select(0);
            check(ui(()->!button().isEnabled()),"incomplete selection cannot submit");
            select(1);
            check(adds==0&&timers==0,"selection alone does not write");
            screenshot("v162-loop-picker.png");
            confirm();waitDone();
            JSONObject partial=task();
            String taskId=partial.getString("id");
            check("partial".equals(partial.optString("phase"))&&partial.optBoolean("resumable")
                    &&"not_executed".equals(partial.getJSONObject("steps").getJSONObject("timer").optString("state"))
                    &&adds==1&&timers==0&&main.agentPlaybackState().getLong("sleep_timer_remaining_ms")==0L,
                    "disconnected before timer: partial, no timer dispatch");
            check(samePlaylist(originalId)&&visible("继续上次任务"),"native exact membership/order and recovery guidance");
            screenshot("v162-loop-partial.png");
            // Discard the runtime, including its ephemeral refs. Only the
            // durable task ID and ordered playlist proof can survive this.
            disconnected=false;
            runtime.shutdown();
            installRuntime();
            ask("继续上次任务");waitDone();
            JSONObject done=task();
            check(proposals==(semantic?1:0)&&taskId.equals(done.getString("id"))&&"done".equals(done.optString("phase"))
                    &&done.getJSONArray("receipts").length()==7&&adds==1&&timers==1&&recommendations==1,
                    "fresh runtime read target again and set only the missing timer");
            check(samePlaylist(originalId)&&timerIs(30)&&visible("睡眠定时：已核验"),"verified 30-minute PlaybackService countdown");
            screenshot("v162-loop-recovered.png");
            // Positive flow with all selected recordings already in the list.
            ask(ASK.replace("30 分钟","15 分钟"));waitForPicker();
            select(0);select(1);select(2);confirm();waitDone();
            check("done".equals(task().optString("phase"))&&samePlaylist(originalId)&&adds==1&&timers==2
                    &&recommendations==2&&timerIs(15)&&visible("已在歌单"),"already present: timer continues without another add");
            if(semantic){
                ask(NOVEL);waitForPicker();
                check(proposals==2&&recommendations==3&&adds==1&&timers==2,"semantic paraphrase stays read-only before user choice");
                select(0);select(1);select(2);confirm();waitDone();
                check("done".equals(task().optString("phase"))&&samePlaylist(originalId)&&adds==1&&timers==3
                        &&proposals==2&&timerIs(15)&&visible("已在歌单"),"semantic paraphrase verified without duplicate write");
            }
            JSONObject after=main.agentPlaybackState();
            check(before.optInt("queue_size")==after.optInt("queue_size")
                    &&before.optInt("queue_index")==after.optInt("queue_index")
                    &&before.optBoolean("playing")==after.optBoolean("playing")
                    &&before.optString("song","").equals(after.optString("song","")),"queue and playback unchanged");
            screenshot("v162-loop-done.png");
            main.agentSetSleepTimerMinutes(0);
            result.putString("checks",report.toString());finish(Activity.RESULT_OK,result);
        }catch(Throwable problem){
            result.putString("failure",android.util.Log.getStackTraceString(problem));
            result.putString("checks",report.toString());
            
            finish(Activity.RESULT_CANCELED,result);
        }
    }
    /** Isolated disposable AVD only. Substitute the HTTP boundary, not the
     * runtime, model wire decoder, choices, library or timer. No real API key. */
    private void injectProposalHttps()throws Exception{
        java.net.URL.setURLStreamHandlerFactory(scheme->!"https".equals(scheme)?null:new java.net.URLStreamHandler(){
            protected java.net.URLConnection openConnection(java.net.URL url)throws java.io.IOException{
                if(!"https://planner.invalid/v1/chat/completions".equals(url.toString()))
                    throw new java.io.IOException("No external HTTPS in planner QA");
                return new java.net.HttpURLConnection(url){
                    final java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();
                    byte[] body;
                    public void connect(){} public void disconnect(){} public boolean usingProxy(){return false;}
                    public java.io.OutputStream getOutputStream(){return out;}
                    public int getResponseCode()throws java.io.IOException{
                        try{
                            JSONObject request=new JSONObject(out.toString("UTF-8"));
                            JSONArray messages=request.getJSONArray("messages"),tools=request.getJSONArray("tools");
                            String name=tools.getJSONObject(0).getJSONObject("function").getString("name");
                            String goal=messages.getJSONObject(1).getString("content");
                            boolean phone=PHONE.equals(goal);
                            if(messages.length()!=2||tools.length()!=1||!"propose_playlist_pick".equals(name)
                                    ||!(phone||NOVEL.equals(goal))||proposals!=(phone?0:1))
                                throw new java.io.IOException("Unexpected tool, history, request or replay");
                            JSONObject args=new JSONObject().put("selection",phone?"我选3首":"你推荐5首，我选3首")
                                    .put("minutes",phone?30:15);
                            JSONObject fn=new JSONObject().put("name",name).put("arguments",args.toString());
                            JSONObject call=new JSONObject().put("id","pick_"+(++proposals)).put("type","function").put("function",fn);
                            JSONObject msg=new JSONObject().put("role","assistant").put("tool_calls",new JSONArray().put(call));
                            JSONObject choice=new JSONObject().put("index",0).put("message",msg).put("finish_reason","tool_calls");
                            body=new JSONObject().put("choices",new JSONArray().put(choice)).toString().getBytes("UTF-8");
                            return 200;
                        }catch(org.json.JSONException malformed){throw new java.io.IOException("Invalid planner HTTP",malformed);}
                    }
                    public String getContentType(){return "application/json";}
                    public java.io.InputStream getInputStream(){return new java.io.ByteArrayInputStream(body);}
                };
            }
        });
        AgentConfigStore config=(AgentConfigStore)read(main,"agentConfig");
        check(config.saveProvider(false,"https://planner.invalid/v1","fixture","fixture-only"),"QA profile only");
    }
    private static Song track(String id){
        return new Song("wy","qa-162-"+id,"循环样本"+id,"合成歌手","样本曲目","",123000);
    }
    private ImportedPlaylist list(){
        return new LibraryStore(getTargetContext()).playlists().stream()
                .filter(p->NAME.equals(p.name)).findFirst().orElseThrow();
    }
    private boolean samePlaylist(String id){
        ImportedPlaylist p=list();
        return p.id.equals(id)&&p.songs.size()==3&&p.songs.get(0).key().equals(track("C").key())
                &&p.songs.get(1).key().equals(track("B").key())&&p.songs.get(2).key().equals(track("A").key());
    }
    private boolean timerIs(int minutes)throws Exception{
        long left=main.agentPlaybackState().getLong("sleep_timer_remaining_ms");
        return left<=minutes*60_000L&&left>minutes*60_000L-60_000L;
    }
    private void installRuntime()throws Exception{
        AgentEnvironment bridge=(AgentEnvironment)Proxy.newProxyInstance(AgentEnvironment.class.getClassLoader(),
                new Class<?>[]{AgentEnvironment.class},(object,method,args)->{
            switch(method.getName()){
                case "agentRecommendations":
                    if(!"daily".equals(args[0])||!Integer.valueOf(5).equals(args[1])||!"R&B".equals(args[2]))
                        throw new AssertionError("unbound search");
                    recommendations++;
                    return List.of(track("A"),track("B"),track("C"),track("D"),track("E"));
                case "agentCategoryRecommendations":return null;
                case "agentPlaybackState":
                    JSONObject state=main.agentPlaybackState();
                    if(disconnected)state.put("connected",false);
                    return state;
                case "agentAddSongsToPlaylist":adds++;break;
                case "agentSetSleepTimerMinutes":timers++;break;
                case "agentPlaylists":case "agentRunMusicEdit":case "agentSleepTimerRemainingMs":break;
                default:throw new AssertionError("unexpected port "+method.getName());
            }
            return method.invoke(main,args);
        });
        ui(()->{
            runtime=new AgentRuntime(main,(AgentConfigStore)read(main,"agentConfig"),new AgentToolRegistry(main,bridge));
            Field f=MainActivity.class.getDeclaredField("agentRuntime");f.setAccessible(true);f.set(main,runtime);
            return null;
        });
    }
    private JSONObject task()throws Exception{
        return new JSONObject(getTargetContext().getSharedPreferences("lunaxy_agent_state_v151",0).getString("task","{}"));
    }
    private void ask(String text)throws Exception{
        await(()->read(panel,"activeTrace")==null&&read(panel,"retiringChoicePanel")==null&&read(panel,"revealingAnswer")==null);
        ui(()->{
            panel.setInputText(text);
            View send=find(panel,v->"发送给 Agent".contentEquals(v.getContentDescription()==null?"":v.getContentDescription()));
            check(send!=null&&send.isEnabled()&&send.performClick(),"composer send");
            return null;
        });
    }
    private void waitForPicker()throws Exception{
        await(()->read(panel,"choicePanel") instanceof View v&&v.isShown()&&v.getHeight()>0
                &&v.getClipBounds()==null&&(int)read(main,"agentPendingTurns")==0);
    }
    private void waitDone()throws Exception{
        await(()->read(panel,"choicePanel")==null&&(int)read(main,"agentPendingTurns")==0
                &&read(panel,"activeTrace")==null&&read(panel,"revealingAnswer")==null);
    }
    private void select(int at)throws Exception{
        ui(()->{
            ListView rows=(ListView)find((View)read(panel,"choicePanel"),v->v instanceof ListView);
            check(rows!=null&&rows.getCount()==5&&rows.performItemClick(rows.getChildAt(at),at,rows.getItemIdAtPosition(at)),
                    "native pick "+at);
            return null;
        });
    }
    private View button()throws Exception{
        return find((View)read(panel,"choicePanel"),v->v instanceof TextView t&&t.getText().toString().startsWith("确认选择"));
    }
    private void confirm()throws Exception{
        ui(()->{View b=button();check(b!=null&&b.isEnabled()&&b.performClick(),"confirmed");return null;});
    }
    private boolean visible(String needle)throws Exception{
        return ui(()->find((View)read(panel,"messages"),v->v instanceof TextView t
                &&t.getText().toString().replace(" ","").contains(needle.replace(" ","")))!=null);
    }
    private static View find(View root,java.util.function.Predicate<View> match){
        if(match.test(root))return root;
        if(root instanceof ViewGroup g)for(int i=0;i<g.getChildCount();i++){
            View found=find(g.getChildAt(i),match);
            if(found!=null)return found;
        }
        return null;
    }
    private void screenshot(String filename)throws Exception{
        SystemClock.sleep(250);
        Bitmap b=getUiAutomation().takeScreenshot();
        if(b!=null)try(FileOutputStream f=getTargetContext().openFileOutput(filename,0)){
            b.compress(Bitmap.CompressFormat.PNG,100,f);b.recycle();
        }
    }
    private static Object read(Object o,String name)throws Exception{
        Field f=o.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(o);
    }
    private <T>T ui(Callable<T> action)throws Exception{
        AtomicReference<T> value=new AtomicReference<>();AtomicReference<Throwable> err=new AtomicReference<>();
        runOnMainSync(()->{try{value.set(action.call());}catch(Throwable ex){err.set(ex);}});
        if(err.get()!=null)throw new AssertionError(err.get());
        return value.get();
    }
    private void await(Callable<Boolean> condition)throws Exception{
        long until=SystemClock.elapsedRealtime()+60000L;
        while(SystemClock.elapsedRealtime()<until){if(Boolean.TRUE.equals(ui(condition)))return;SystemClock.sleep(75);}
        throw new AssertionError("timeout: "+report);
    }
    private void check(boolean ok,String label){if(!ok)throw new AssertionError(label);report.append(label).append("; ");}
}
