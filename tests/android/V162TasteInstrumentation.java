package com.xingyu.music.qa;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.TextView;
import com.xingyu.music.MainActivity;
import com.xingyu.music.agent.*;
import com.xingyu.music.agent.AgentTasteFeedback.*;
import com.xingyu.music.model.Song;
import com.xingyu.music.ui.AgentPanel;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONObject;

/** Disposable Android 16 emulator. Only the external music catalog is replaced.
 * Real activity, recommendation chip, registered tools, app storage, preference
 * card, scope editor, queue/service readback. Requires -e isolated_emulator 1. */
public final class V162TasteInstrumentation extends Instrumentation {
    private MainActivity main;
    private AgentPanel panel;
    private AgentRuntime runtime;
    private boolean allowed;
    private volatile int reads;
    private final StringBuilder report=new StringBuilder();
    private String step="start";
    @Override public void onCreate(Bundle args){
        super.onCreate(args);allowed=args!=null&&"1".equals(args.getString("isolated_emulator"));start();
    }
    @Override public void onStart(){
        Bundle result=new Bundle();
        try{
            if(!allowed||!(Build.HARDWARE.contains("ranchu")||Build.HARDWARE.contains("goldfish")
                    ||Build.FINGERPRINT.contains("generic")))throw new AssertionError("Disposable emulator only");
            Context c=getTargetContext();
            c.getSharedPreferences("lunaxy_onboarding",Context.MODE_PRIVATE).edit().putBoolean("first_run_guide_v1_done",true).commit();
            ActivityMonitor monitor=addMonitor(MainActivity.class.getName(),null,false);
            c.startActivity(new Intent(c,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            main=(MainActivity)waitForMonitorWithTimeout(monitor,60000L);
            if(main==null)throw new AssertionError("MainActivity did not launch");
            waitUntil(()->Boolean.TRUE.equals(read(main,"startupComplete"))&&main.agentPlaybackState().optBoolean("connected"));
            AgentEnvironment env=(AgentEnvironment)Proxy.newProxyInstance(AgentEnvironment.class.getClassLoader(),
                    new Class<?>[]{AgentEnvironment.class},(obj,m,args)->{
                if(!"agentRecommendations".equals(m.getName())||args.length!=3||!"R&B".equals(args[2]))
                    throw new AssertionError("Unexpected port: "+m.getName());
                reads++;
                List<Song> rows=List.of(song("a","蓝色地平线","甲"),song("b","季风","乙"),song("c","凌晨四点","甲"),
                        song("d","季风","丙"),song("e","与海","丁"),song("f","灯塔","戊"),song("g","潮汐","己"));
                return rows.subList(0,Math.min((int)args[1],rows.size()));
            });
            ui(()->{
                Method open=MainActivity.class.getDeclaredMethod("showAgentPanel");open.setAccessible(true);open.invoke(main);
                panel=(AgentPanel)read(main,"agentPanel");
                runtime=new AgentRuntime(c,(AgentConfigStore)read(main,"agentConfig"),new AgentToolRegistry(c,env));
                field(main,"agentRuntime").set(main,runtime);
                return null;
            });
            JSONObject before=main.agentPlaybackState();
            List<String> queue=keys(main.agentQueueSnapshot()),favorites=keys(main.agentFavorites());
            check(runtime.feedback().rules().isEmpty(),"fresh local preferences");
            SystemClock.sleep(550);
            ask();
            check(items().size()==5&&items().get(0).title().equals("蓝色地平线"),"real R&B chip → verified native offer");
            screenshot("v162-taste-feedback.png");
            tap("多来点这种",false);
            awaitEdited(Action.MORE,Scope.NEXT);
            ask();
            check(items().get(0).title().equals("凌晨四点")&&items().stream().noneMatch(it->it.title().equals("蓝色地平线"))
                    &&runtime.feedback().rules().isEmpty(),"V162 taste one-shot rerank consumed exactly once");
            ask();
            check(items().get(0).title().equals("蓝色地平线"),"subsequent discovery no longer boosted");
            tap("下一条推荐",false);
            waitUntil(()->label(card(),"2/5   季风 · 乙")!=null);
            tap("上一条推荐",false);
            waitUntil(()->label(card(),"1/5   蓝色地平线 · 甲")!=null);
            tap("下一条推荐",false);
            waitUntil(()->label(card(),"2/5   季风 · 乙")!=null);
            check((int)ui(()->read(card(),"index"))==1,"V162 next / previous / next via real touch");
            tap("这首不喜欢",false);
            awaitEdited(Action.HIDE_TRACK,Scope.NEXT);
            check(runtime.feedback().rules().get(0).seed().artist().equals("乙"),"dislike bound exact artist");
            openManager();
            tap("长期",true);
            waitUntil(()->readyManager()&&runtime.feedback().rules().get(0).scope()==Scope.ALWAYS);
            check(((AgentTasteFeedback)read(new AgentToolRegistry(c,env),"feedback")).rules().get(0).scope()==Scope.ALWAYS,
                    "long-term decision survives new preferences reader");
            screenshot("v162-taste-manage.png");
            closeManager();
            ask();
            check(items().stream().noneMatch(it->it.artist().equals("乙"))&&items().stream().anyMatch(it->it.title().equals("季风")
                    &&it.artist().equals("丙")),"same title other artist remains");
            tap("今晚别推这类",false);
            waitUntil(()->!Boolean.TRUE.equals(read(card(),"editing"))&&runtime.feedback().rules().size()==2);
            int count=reads;
            ask();
            check(items().isEmpty()&&count==reads&&runtime.feedback().rules().stream().anyMatch(
                    r->r.action()==Action.MUTE&&r.scope()==Scope.NIGHT&&r.end()>System.currentTimeMillis()),
                    "night muted both recommendation and fallback");
            openManager();
            for(int n=2;n>0;n--){
                final int expected=n-1;
                tap("移除",true);waitUntil(()->readyManager()&&runtime.feedback().rules().size()==expected);
            }
            closeManager();
            ask();
            check(items().size()==5&&items().get(1).artist().equals("乙")&&reads==count+1,
                    "V162 taste scope edit, mute and deletion verified");
            JSONObject after=main.agentPlaybackState();
            check(queue.equals(keys(main.agentQueueSnapshot()))&&favorites.equals(keys(main.agentFavorites()))
                    &&before.optBoolean("playing")==after.optBoolean("playing")
                    &&before.optInt("queue_index")==after.optInt("queue_index")
                    &&before.optString("song").equals(after.optString("song")),"feedback leaves playback and favorites unchanged");
            result.putString("checks",report.toString());finish(Activity.RESULT_OK,result);
        }catch(Throwable error){
            try{screenshot("v162-taste-failure.png");}catch(Throwable ignored){}
            result.putString("failure",step+": "+android.util.Log.getStackTraceString(error));
            result.putString("checks",report.toString());finish(Activity.RESULT_CANCELED,result);
        }
    }
    private static Song song(String id,String title,String artist){return new Song("wy",id,title,artist,"模拟曲库","",114000L);}
    private static List<String> keys(List<Song> songs){List<String> out=new ArrayList<>();for(Song s:songs)out.add(s.key());return out;}
    private void ask() throws Exception {
        step="ask "+reads;
        View old=ui(this::card);
        ui(()->{
            View chip=label((View)read(panel,"suggestions"),"给我 5 首 R&B");
            if(chip==null||!chip.isShown()||!chip.getGlobalVisibleRect(new Rect())||!chip.performClick())throw new AssertionError("chip");
            return null;
        });
        waitUntil(()->card()!=null&&card()!=old&&card().getHeight()>0&&read(panel,"revealingAnswer")==null
                &&read(panel,"activeTrace")==null&&(int)read(main,"agentPendingTurns")==0);
        SystemClock.sleep(300);
    }
    private void awaitEdited(Action a,Scope scope)throws Exception{
        waitUntil(()->!Boolean.TRUE.equals(read(card(),"editing"))&&runtime.feedback().rules().stream()
                .anyMatch(r->r.action()==a&&r.scope()==scope));
    }
    private View card()throws Exception{return (View)read(panel,"feedbackCard");}
    private List<Item> items()throws Exception{return ui(()->((Offer)read(card(),"offer")).items());}
    private View manager()throws Exception{return (View)read(panel,"feedbackManager");}
    private boolean readyManager()throws Exception{
        return manager()!=null&&manager().getHeight()>0&&!Boolean.TRUE.equals(read(manager(),"saving"))
                &&(float)read(manager(),"fraction")>=.999f;
    }
    private void openManager()throws Exception{tap("管理偏好",false);waitUntil(this::readyManager);}
    private void closeManager()throws Exception{tap("完成",true);waitUntil(()->manager()==null);}
    private void tap(String name,boolean sheet)throws Exception{
        step="tap "+name;
        waitUntil(()->{
            View target=label(sheet?manager():card(),name);
            return target!=null&&target.isShown()&&target.isEnabled()&&target.getGlobalVisibleRect(new Rect());
        });
        Rect r=ui(()->{
            View target=label(sheet?manager():card(),name);
            // The transformed origin of a 180° button is its bottom-right, not
            // top-left. Translate actual visible root bounds into screen space.
            Rect visible=new Rect();
            if(!target.isClickable()||!target.getGlobalVisibleRect(visible)||visible.isEmpty())
                throw new AssertionError("button not hittable "+name);
            if(main.getWindow().getDecorView().getRootWindowInsets().isVisible(WindowInsets.Type.ime()))
                throw new AssertionError("IME opened");
            int[] origin=new int[2];target.getRootView().getLocationOnScreen(origin);
            visible.offset(origin[0],origin[1]);
            step="tap "+name+" bounds="+visible.toShortString()+" follow="+read(panel,"followLatest");
            if(!sheet){
                int[] dock=new int[2];((View)read(panel,"bottomDock")).getLocationOnScreen(dock);
                if(visible.centerY()>=dock[1])throw new AssertionError("composer covers target: "+step);
            }
            return visible;
        });
        long start=SystemClock.uptimeMillis();
        for(int action:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP}){
            MotionEvent e=MotionEvent.obtain(start,SystemClock.uptimeMillis(),action,r.centerX(),r.centerY(),0);
            e.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
            try{sendPointerSync(e);}finally{e.recycle();}
            SystemClock.sleep(80);
        }
    }
    private void screenshot(String filename)throws Exception{
        SystemClock.sleep(350);Bitmap b=getUiAutomation().takeScreenshot();
        try(FileOutputStream out=getTargetContext().openFileOutput(filename,0)){b.compress(Bitmap.CompressFormat.PNG,100,out);b.recycle();}
    }
    private static View label(View v,String name){
        if(v==null)return null;
        if(name.equals(v.getContentDescription())||v instanceof TextView t&&name.contentEquals(t.getText()))return v;
        if(v instanceof ViewGroup g)for(int i=0;i<g.getChildCount();i++){
            View found=label(g.getChildAt(i),name);if(found!=null)return found;
        }
        return null;
    }
    private static Field field(Object o,String name)throws Exception{Field f=o.getClass().getDeclaredField(name);f.setAccessible(true);return f;}
    private static Object read(Object o,String name)throws Exception{return field(o,name).get(o);}
    private <T>T ui(Callable<T> action)throws Exception{
        AtomicReference<T> value=new AtomicReference<>();AtomicReference<Throwable> error=new AtomicReference<>();
        runOnMainSync(()->{try{value.set(action.call());}catch(Throwable t){error.set(t);}});
        if(error.get()!=null)throw new AssertionError(error.get());return value.get();
    }
    private void waitUntil(Callable<Boolean> condition)throws Exception{
        long end=SystemClock.elapsedRealtime()+30000L;
        while(SystemClock.elapsedRealtime()<end){if(Boolean.TRUE.equals(ui(condition)))return;SystemClock.sleep(80);}
        throw new AssertionError("timeout: "+step+" "+report);
    }
    private void check(boolean ok,String label){if(!ok)throw new AssertionError(label);report.append(label).append("; ");}
}
