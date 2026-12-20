package com.xingyu.music.qa;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import com.xingyu.music.MainActivity;
import com.xingyu.music.agent.AgentConfigStore;
import com.xingyu.music.data.PlaybackSessionStore;
import com.xingyu.music.model.Song;
import com.xingyu.music.ui.AgentPanel;
import org.json.JSONObject;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/** Live provider and production UI/registry. Only the initial queue is seeded. */
public final class AgnesLiveInstrumentation extends Instrumentation {
    private static final String BASE="https://apihub.agnes-ai.com/v1", MODEL="agnes-3.0-flash";
    private static final String PKG="com.xingyu.music";
    private MainActivity main;
    private AgentPanel panel;
    private boolean isolated;
    private String phase="setup";
    private final StringBuilder checks=new StringBuilder();
    private final StringBuilder failures=new StringBuilder();
    private int checksFailed;
    @Override public void onCreate(Bundle args){
        super.onCreate(args);
        isolated=args!=null&&"1".equals(args.getString("isolated_emulator"));
        start();
    }
    @Override public void onStart(){
        Bundle result=new Bundle();
        AgentConfigStore config=null;
        boolean success=false;
        try {
            Context context=getTargetContext();
            PlaybackSessionStore disk=new PlaybackSessionStore(context);
            check(isolated&&PKG.equals(context.getPackageName())&&(Build.HARDWARE.contains("ranchu")||Build.HARDWARE.contains("goldfish"))
                    &&(context.getApplicationInfo().flags&ApplicationInfo.FLAG_DEBUGGABLE)!=0&&disk.load()==null,
                    "isolated clean debug emulator");
            // Read once from the private debug app directory; never argv, stdout,
            // exception text, or a public file. Use the real Android Keystore.
            phase="provider configuration";
            byte[] secret;
            java.io.File input=new java.io.File(context.getFilesDir(),"qa-agnes-key");
            try(java.io.FileInputStream in=new java.io.FileInputStream(input)){
                secret=new byte[4097];
                int len=0,count;
                while(len<secret.length&&(count=in.read(secret,len,secret.length-len))>0)len+=count;
                check(len>0&&len<secret.length,"received bounded private input");
                config=new AgentConfigStore(context);
                check(config.saveProvider(false,BASE,MODEL,new String(secret,0,len,StandardCharsets.UTF_8).trim())
                        &&!config.apiKey().isEmpty(),"saved production provider in Android Keystore");
                java.util.Arrays.fill(secret,(byte)0);
            }finally{check(input.delete()||!input.exists(),"deleted temporary input");}

            phase="activity startup";
            check(disk.save(List.of(song("a","山色"),song("b","云影"),song("c","月光"),song("d","晚风")),
                    0,1200,180000,true),"seeded paused queue");
            context.getSharedPreferences("lunaxy_onboarding",Context.MODE_PRIVATE).edit()
                    .putBoolean("first_run_guide_v1_done",true).commit();
            ActivityMonitor monitor=addMonitor(MainActivity.class.getName(),null,false);
            context.startActivity(new Intent(context,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            main=(MainActivity)waitForMonitorWithTimeout(monitor,60000);
            check(main!=null,"launched production Activity");
            await(()->read(main,"agentRuntime")!=null&&Boolean.TRUE.equals(read(main,"startupComplete"))
                    &&main.agentPlaybackState().optBoolean("connected"));
            ui(()->{
                Method open=MainActivity.class.getDeclaredMethod("showAgentPanel");
                open.setAccessible(true);open.invoke(main);
                panel=(AgentPanel)read(main,"agentPanel");
                return null;
            });
            check("abcd".equals(queue()),"initial exact queue order");
            JSONObject before=main.agentPlaybackState();

            runScenario("live model plain chat",()->{
            ask("爵士乐里的切分节奏是什么意思？用一句中文解释。");
            JSONObject chat=task();
            check(chat.optBoolean("answered")&&"abcd".equals(queue()),"live text reply with unchanged queue");
            });

            runScenario("live model queue read",()->{
            ask("我当前的播放列表里有啥");
            JSONObject read=task();
            check("done".equals(read.optString("phase"))&&verified(read,"get_play_queue")
                    &&"abcd".equals(queue()),"live queue query and native readback, no mutation");
            });

            runScenario("read-only queue paraphrase",()->{
            ask("我先保持原样。接下来排着哪些歌？列出来就好，别动顺序。");
            JSONObject phrased=task();
            check("done".equals(phrased.optString("phase"))&&verified(phrased,"get_play_queue")
                    &&"abcd".equals(queue()),"natural queue paraphrase verified without writes");
            });

            runScenario("read-only recommendations",()->{
            ask("推荐几首歌但不要播放");
            JSONObject recommendations=task();
            check("done".equals(recommendations.optString("phase"))
                    &&verified(recommendations,"get_personalized_recommendations")&&"abcd".equals(queue())
                    &&main.agentPlaybackState().optBoolean("playing")==before.optBoolean("playing"),
                    "read-only recommendations were verified without changing playback");
            });

            runScenario("live model queued move and timer",()->{
            ask("把播放队列第2首移动到第3首，然后设置30分钟后暂停。");
            JSONObject done=task(),after=main.agentPlaybackState();
            long remaining=after.optLong("sleep_timer_remaining_ms",-1);
            check("done".equals(done.optString("phase"))&&verified(done,"edit_play_queue")
                    &&verified(done,"set_sleep_timer")&&"acbd".equals(queue())
                    &&before.optBoolean("playing")==after.optBoolean("playing")
                    &&after.optInt("queue_index",-1)==0&&remaining>1_740_000L&&remaining<=1_800_000L,
                    "live model moved exact queue item and set 30-minute PlaybackService timer without switching");
            });

            runScenario("natural-language reordering and multi-step continuation",()->{
            check("acbd".equals(queue()),"previous state verified before follow-up");
            ask("云影放回月光前面吧，别切到那首。弄完再把停播倒计时改成二十分钟。");
            JSONObject restated=task(),last=main.agentPlaybackState();
            long timer=last.optLong("sleep_timer_remaining_ms",-1);
            check("done".equals(restated.optString("phase"))&&(verified(restated,"edit_play_queue")||verified(restated,"add_to_queue"))
                    &&verified(restated,"set_sleep_timer")&&"abcd".equals(queue())
                    &&last.optInt("queue_index",-1)==0
                    &&last.optBoolean("playing")==before.optBoolean("playing")
                    &&timer>1_140_000L&&timer<=1_200_000L,
                    "named-anchor paraphrase restores exact queue order and replaces timer");
            });
            result.putString("checks",checks.toString());
            result.putString("case_failures",failures.toString());
            success=checksFailed==0;
        }catch(Throwable error){
            result.putString("failure_stage",phase);
            result.putString("failure_type",error.getClass().getSimpleName());
            result.putString("checks",checks.toString());
            try{result.putString("task_phase",task().optString("phase"));}catch(Exception ignored){}
        }finally{
            if(config!=null&&!config.saveProvider(false,BASE,MODEL,"")){
                success=false;result.putString("failure_stage","provider cleanup");
            }
        }
        finish(success?Activity.RESULT_OK:Activity.RESULT_CANCELED,result);
    }
    private interface Scenario { void run() throws Exception; }
    private void runScenario(String label,Scenario scenario){
        phase=label;
        try { scenario.run(); }
        catch (AssertionError | Exception problem) {
            checksFailed++;
            failures.append(label).append('=').append(problem.getClass().getSimpleName());
            try {
                JSONObject current=task();
                failures.append('/').append(current.optString("phase"));
                String route=current.optString("semantic_route");
                if (route.matches("[a-z_]{1,26}")) failures.append("/route=").append(route);
                var receipts=current.optJSONArray("receipts");
                if(receipts!=null)for(int i=0;i<receipts.length()&&i<8;i++){
                    JSONObject item=receipts.optJSONObject(i);
                    if(item==null)continue;
                    String name=item.optString("name"),state=item.optString("state");
                    if(name.matches("[a-z_]{1,48}")&&state.matches("[a-z_]{1,20}"))
                        failures.append('/').append(name).append(':').append(state);
                }
            } catch (Exception ignored) {}
            failures.append("; ");
        }
    }
    private static Song song(String id,String title){
        return new Song("wy","qa-agnes-"+id,title,"合成歌手","QA 合成队列","",180000);
    }
    private String queue(){
        return main.agentQueueSnapshot().stream().map(s->s.sourceId.replace("qa-agnes-",""))
                .collect(Collectors.joining());
    }
    private JSONObject task()throws Exception{
        // Read exactly the existing task checkpoint, not secret preferences.
        Class<?> c=Class.forName("com.xingyu.music.agent.AgentLocalState");
        var init=c.getDeclaredConstructor(Context.class);init.setAccessible(true);
        Method object=c.getDeclaredMethod("object",String.class);object.setAccessible(true);
        return (JSONObject)object.invoke(init.newInstance(getTargetContext()),"task");
    }
    private static boolean verified(JSONObject task,String name){
        var events=task.optJSONArray("receipts");
        if(events==null)return false;
        for(int i=0;i<events.length();i++){
            JSONObject row=events.optJSONObject(i);
            if(row!=null&&name.equals(row.optString("name"))&&"verified".equals(row.optString("state")))return true;
        }
        return false;
    }
    private void ask(String input)throws Exception{
        ui(()->{
            panel.setInputText(input);
            View send=find(panel,v->"发送给 Agent".contentEquals(v.getContentDescription()==null?"":v.getContentDescription()));
            check(send!=null&&send.isEnabled()&&send.performClick(),"submitted "+phase+" through composer");
            return null;
        });
        await(()->input.equals(task().optString("goal"))&&(int)read(main,"agentPendingTurns")==0
                &&read(panel,"activeTrace")==null&&read(panel,"revealingAnswer")==null);
    }
    private static View find(View root,Predicate<View> filter){
        if(filter.test(root))return root;
        if(root instanceof ViewGroup group)for(int i=0;i<group.getChildCount();i++){
            View match=find(group.getChildAt(i),filter);if(match!=null)return match;
        }
        return null;
    }
    private static Object read(Object target,String name)throws Exception{
        Field field=target.getClass().getDeclaredField(name);field.setAccessible(true);return field.get(target);
    }
    private <T>T ui(Callable<T> action)throws Exception{
        AtomicReference<T> value=new AtomicReference<>();
        AtomicReference<Throwable> error=new AtomicReference<>();
        runOnMainSync(()->{try{value.set(action.call());}catch(Throwable err){error.set(err);}});
        if(error.get()!=null)throw new IllegalStateException(error.get());
        return value.get();
    }
    private void await(Callable<Boolean> action)throws Exception{
        long deadline=SystemClock.elapsedRealtime()+150_000L;
        while(SystemClock.elapsedRealtime()<deadline){if(Boolean.TRUE.equals(ui(action)))return;SystemClock.sleep(100);}
        throw new AssertionError("timed out");
    }
    private void check(boolean ok,String label){
        if(!ok)throw new AssertionError(label);
        checks.append(label).append("; ");
    }
}
