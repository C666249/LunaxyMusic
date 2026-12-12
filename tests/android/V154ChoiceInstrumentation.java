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
import android.view.WindowInsets;
import android.widget.ListView;
import android.widget.TextView;
import com.xingyu.music.MainActivity;
import com.xingyu.music.agent.*;
import com.xingyu.music.model.Song;
import com.xingyu.music.ui.AgentPanel;
import java.io.FileOutputStream;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONObject;

/** Test APK only. Launch on newly provisioned emulator with -e isolated_emulator 1;
 * no provider credentials, no live catalog, no edits to user data or release code. */
public final class V154ChoiceInstrumentation extends Instrumentation {
    MainActivity main;AgentPanel panel;AgentRuntime original,test;boolean allowed;
    final List<Song> queue=new ArrayList<>();final List<Song> saved=new ArrayList<>();
    int writes;final StringBuilder report=new StringBuilder();
    @Override public void onCreate(Bundle args){super.onCreate(args);allowed=args!=null&&"1".equals(args.getString("isolated_emulator"));start();}
    @Override public void onStart(){
        Bundle result=new Bundle();
        try{
            if(!allowed||!(Build.HARDWARE.contains("ranchu")||Build.HARDWARE.contains("goldfish")||Build.FINGERPRINT.contains("generic")))
                throw new AssertionError("Disposable emulator only");
            Context c=getTargetContext();
            c.getSharedPreferences("lunaxy_onboarding", Context.MODE_PRIVATE).edit().putBoolean("first_run_guide_v1_done",true).commit();
            Intent intent=new Intent(c,MainActivity.class);intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ActivityMonitor monitor=addMonitor(MainActivity.class.getName(),null,false);
            c.startActivity(intent);
            main=(MainActivity)waitForMonitorWithTimeout(monitor,60000L);
            if(main==null)throw new AssertionError("MainActivity did not launch");waitUntil(()->read(main,"agentRuntime")!=null);
            queue.add(new Song("wy","fixture-a","回声","甲·录音室","演示","",86000));
            queue.add(new Song("wy","fixture-b","回声","乙·现场","演示","",95000));
            queue.add(new Song("wy","fixture-c","晨光","丙","演示","",112000));
            AgentEnvironment env=(AgentEnvironment)Proxy.newProxyInstance(AgentEnvironment.class.getClassLoader(),new Class<?>[]{AgentEnvironment.class},(obj,m,args)->{
                switch(m.getName()){
                case "agentQueueSnapshot":return new ArrayList<>(queue);
                case "agentPlaybackState":return new JSONObject().put("connected",true).put("queue_index",0).put("playing",true)
                    .put("queue_size",queue.size()).put("song",new JSONObject().put("key",queue.get(0).key()).put("title",queue.get(0).title));
                case "agentStoredFavorites":case "agentFavorites":synchronized(saved){return new ArrayList<>(saved);}
                case "agentSaveFavorites":synchronized(saved){saved.clear();saved.addAll((List<Song>)args[0]);writes++;}return null;
                case "agentRunMusicEdit":runOnMainSync((Runnable)args[0]);return null;
                default:throw new AssertionError("Unexpected native call "+m.getName());
                }
            });
            waitUntil(()->Boolean.TRUE.equals(read(main,"startupComplete")));
            ui(()->{Method open=main.getClass().getDeclaredMethod("showAgentPanel");open.setAccessible(true);open.invoke(main);
                panel=(AgentPanel)read(main,"agentPanel");original=(AgentRuntime)read(main,"agentRuntime");
                AgentConfigStore config=(AgentConfigStore)read(main,"agentConfig");
                test=new AgentRuntime(c,config,new AgentToolRegistry(c,env));field(main,"agentRuntime").set(main,test);return null;});
            ask();waitUntil(()->read(panel,"choicePanel") instanceof View view && view.getHeight()>0);
            ui(()->{
                View card=(View)read(panel,"choicePanel");View edit=(View)read(panel,"input");
                int[] cardXY=new int[2],inputXY=new int[2];card.getLocationOnScreen(cardXY);edit.getLocationOnScreen(inputXY);
                check(card.getHeight()>0&&cardXY[1]+card.getHeight()<=inputXY[1],"choice docks above input");
                check(!imeOpen(),"showing choice did not open keyboard");
                if(Build.VERSION.SDK_INT>=33)check(card.getBackground().getClass().getSimpleName().equals("LabLiquidGlassDrawable"),"native shader material");
                check(card.getParent()!=null&&card.getVisibility()==View.VISIBLE,"choice visible");return null;
            });
            screenshot("v154-choice-idle.png");
            pick(1);screenshot("v154-choice-selected.png");
            check(writes==0,"selection alone never wrote");
            ui(()->{findText((View)read(panel,"choicePanel"),"确认选择").performClick();return null;});
            waitUntil(()->writes==1&&(int)read(main,"agentPendingTurns")==0);
            synchronized(saved){check(saved.size()==1&&saved.get(0).key().equals(queue.get(1).key()),"commit selected exact recording");}
            ui(()->{check(read(panel,"choicePanel")==null&&!imeOpen(),"committing retires choice without keyboard");return null;});
            ask();waitUntil(()->read(panel,"choicePanel") instanceof View view && view.getHeight()>0);pick(0);
            ui(()->{findText((View)read(panel,"choicePanel"),"取消").performClick();return null;});
            waitUntil(()->read(panel,"choicePanel")==null&&(int)read(main,"agentPendingTurns")==0);check(writes==1,"cancel never wrote");
            ask();waitUntil(()->read(panel,"choicePanel") instanceof View view && view.getHeight()>0);pick(0);
            ui(()->{Collections.swap(queue,0,1);findText((View)read(panel,"choicePanel"),"确认选择").performClick();return null;});
            waitUntil(()->read(panel,"choicePanel")==null&&(int)read(main,"agentPendingTurns")==0);check(writes==1,"changed queue rejected");
            result.putString("checks",report.toString());finish(Activity.RESULT_OK,result);
        }catch(Throwable error){result.putString("failure",android.util.Log.getStackTraceString(error));result.putString("checks",report.toString());finish(Activity.RESULT_CANCELED,result);}
    }
    private void ask()throws Exception{
        ui(()->{panel.setInputText("收藏播放队列里的《回声》");View send=desc(panel,"发送给 Agent");check(send!=null,"found real composer send");send.performClick();return null;});
    }
    private void pick(int at)throws Exception{
        ui(()->{View card=(View)read(panel,"choicePanel");ListView list=(ListView)byType(card,ListView.class);
            check(list!=null&&list.getCount()==2,"two real same-title options");
            list.performItemClick(list.getChildAt(at),at,list.getItemIdAtPosition(at));return null;});
    }
    private boolean imeOpen(){WindowInsets wi=main.getWindow().getDecorView().getRootWindowInsets();return Build.VERSION.SDK_INT>=30&&wi!=null&&wi.isVisible(WindowInsets.Type.ime());}
    private void screenshot(String filename)throws Exception{SystemClock.sleep(300);Bitmap b=getUiAutomation().takeScreenshot();if(b!=null)try(FileOutputStream f=getTargetContext().openFileOutput(filename,0)){b.compress(Bitmap.CompressFormat.PNG,100,f);b.recycle();}}
    private static Field field(Object o,String name)throws Exception{Field f=o.getClass().getDeclaredField(name);f.setAccessible(true);return f;}
    private static Object read(Object o,String name)throws Exception{return field(o,name).get(o);}
    private <T>T ui(Callable<T> action)throws Exception{AtomicReference<T> v=new AtomicReference<>();AtomicReference<Throwable> t=new AtomicReference<>();runOnMainSync(()->{try{v.set(action.call());}catch(Throwable ex){t.set(ex);}});if(t.get()!=null)throw new AssertionError(t.get());return v.get();}
    private void waitUntil(Callable<Boolean> condition)throws Exception{long limit=SystemClock.elapsedRealtime()+90000;while(SystemClock.elapsedRealtime()<limit){if(Boolean.TRUE.equals(ui(condition)))return;SystemClock.sleep(80);}throw new AssertionError("timeout: "+report);}
    private void check(boolean ok,String label){if(!ok)throw new AssertionError(label);report.append(label).append("; ");}
    private static View desc(View v,String desc){if(desc.contentEquals(v.getContentDescription()==null?"":v.getContentDescription()))return v;if(v instanceof ViewGroup g)for(int i=0;i<g.getChildCount();i++){View q=desc(g.getChildAt(i),desc);if(q!=null)return q;}return null;}
    private static View byType(View v,Class<?> type){if(type.isInstance(v))return v;if(v instanceof ViewGroup g)for(int i=0;i<g.getChildCount();i++){View q=byType(g.getChildAt(i),type);if(q!=null)return q;}return null;}
    private static TextView findText(View v,String text){if(v instanceof TextView t&&t.getText().toString().startsWith(text))return t;if(v instanceof ViewGroup g)for(int i=0;i<g.getChildCount();i++){TextView t=findText(g.getChildAt(i),text);if(t!=null)return t;}return null;}
}
