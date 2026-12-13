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

/** Real Android composer, LibraryStore and PlaybackService. Only the catalog
 * and one simulated disconnection are injected. Run on a disposable AVD. */
public final class V162LoopInstrumentation extends Instrumentation {
    private static final String NAME="星夜循环验收";
    private static final String ASK="推荐几首适合夜晚听的 R&B，让我点选三首。选完后，把选中的歌加到「"+NAME
            +"」歌单。如果已有同名歌单，就用已有的，不要重复创建，也不要播放。再设 30 分钟后暂停。";
    private MainActivity main;
    private AgentPanel panel;
    private AgentRuntime runtime;
    private boolean isolated;
    private volatile boolean disconnected;
    private volatile int recommendations,adds,timers;
    private final StringBuilder report=new StringBuilder();
    @Override public void onCreate(Bundle args){
        super.onCreate(args);
        isolated=args!=null&&"1".equals(args.getString("isolated_emulator"));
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
            installRuntime();
            disconnected=true;
            ask(ASK);
            waitForPicker();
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
            check(taskId.equals(done.getString("id"))&&"done".equals(done.optString("phase"))
                    &&done.getJSONArray("receipts").length()==7&&adds==1&&timers==1&&recommendations==1,
                    "fresh runtime read target again and set only the missing timer");
            check(samePlaylist(originalId)&&timerIs(30)&&visible("睡眠定时：已核验"),"verified 30-minute PlaybackService countdown");
            screenshot("v162-loop-recovered.png");
            // Positive flow with all selected recordings already in the list.
            ask(ASK.replace("30 分钟","15 分钟"));waitForPicker();
            select(0);select(1);select(2);confirm();waitDone();
            check("done".equals(task().optString("phase"))&&samePlaylist(originalId)&&adds==1&&timers==2
                    &&recommendations==2&&timerIs(15)&&visible("已在歌单"),"already present: timer continues without another add");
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
            try{result.putString("task",task().toString());}catch(Exception ignored){}
            finish(Activity.RESULT_CANCELED,result);
        }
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
