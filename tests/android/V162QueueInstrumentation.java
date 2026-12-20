package com.xingyu.music.qa;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Log;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.ListView;
import android.widget.TextView;
import com.xingyu.music.MainActivity;
import com.xingyu.music.agent.*;
import com.xingyu.music.data.PlaybackSessionStore;
import com.xingyu.music.model.Song;
import com.xingyu.music.ui.AgentPanel;
import java.io.FileOutputStream;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import com.xingyu.music.download.OfflineStore;
import java.lang.reflect.*;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONObject;

/** Catalog fixture only. Composer -> native runtime -> UI -> paused PlaybackService -> disk.
 * Run on a clean debug emulator with -e isolated_emulator 1. No model key, no network audio. */
public final class V162QueueInstrumentation extends Instrumentation {
    private MainActivity main;
    private AgentPanel panel;
    private PlaybackSessionStore disk;
    private boolean isolated;
    private final StringBuilder report=new StringBuilder();
    private final static String NAMED="把《星夜》、《晚风》和《蓝调》按顺序插在《轨迹》后面，别切歌";
    private static Song song(String id,String title,String artist){
        return new Song("wy",id,title,artist,"fixture","",180000L);
    }
    @Override public void onCreate(Bundle args){
        super.onCreate(args);
        isolated=args!=null&&"1".equals(args.getString("isolated_emulator"));start();
    }
    @Override public void onStart(){
        Bundle out=new Bundle();
        try{
            Context c=getTargetContext();
            boolean emulator=Build.FINGERPRINT.contains("emulator")||Build.HARDWARE.contains("ranchu")
                    ||Build.HARDWARE.contains("goldfish")||Build.PRODUCT.startsWith("sdk");
            disk=new PlaybackSessionStore(c);
            check(isolated&&emulator&&(c.getApplicationInfo().flags&ApplicationInfo.FLAG_DEBUGGABLE)!=0
                    &&disk.load()==null,"isolated clean debug emulator");
            check(disk.save(List.of(song("a","正在播放","甲"),song("b","轨迹","甲"),song("c","晨光","甲"),
                    song("d","轨迹","乙"),song("e","尾声","甲")),0,1200,180000,true),"seed paused queue");
            c.getSharedPreferences("lunaxy_onboarding",Context.MODE_PRIVATE).edit()
                    .putBoolean("first_run_guide_v1_done",true).commit();
            ActivityMonitor monitor=addMonitor(MainActivity.class.getName(),null,false);
            c.startActivity(new Intent(c,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            main=(MainActivity)waitForMonitorWithTimeout(monitor,60000L);
            check(main!=null,"launched activity");
            waitUntil(()->Boolean.TRUE.equals(read(main,"startupComplete"))&&read(main,"agentRuntime")!=null
                    &&main.agentPlaybackState().optBoolean("connected"));
            // Delegate all queue snapshots and mutations to the live activity.
            AgentEnvironment env=(AgentEnvironment)Proxy.newProxyInstance(AgentEnvironment.class.getClassLoader(),
                    new Class<?>[]{AgentEnvironment.class},(object,method,args)->{
                if(method.getName().equals("agentRecommendations"))
                    return List.of(song("x","星夜","甲"),song("y","晚风","乙"),song("z","蓝调","丙"),song("u","蓝雨","丁"),song("v","夏夜","戊"));
                if(method.getName().equals("agentSearchCatalog")&&"晨星".equals(args[0]))
                    return List.of(song("s","晨星","丙"));
                if(method.getName().equals("agentSearchCatalog")||method.getName().equals("agentCategoryRecommendations"))
                    throw new AssertionError("Unexpected catalog lookup");
                try{return method.invoke(main,args);}catch(InvocationTargetException e){throw e.getCause();}
            });
            ui(()->{
                Method open=main.getClass().getDeclaredMethod("showAgentPanel");open.setAccessible(true);open.invoke(main);
                panel=(AgentPanel)read(main,"agentPanel");
                AgentConfigStore config=(AgentConfigStore)read(main,"agentConfig");
                check(config.apiKey().isEmpty(),"no model credentials");
                field(main,"agentRuntime").set(main,new AgentRuntime(c,config,new AgentToolRegistry(c,env)));
                return null;
            });
            ui(()->{
                for(String name:new String[]{"showImportDialog","showPlatformImportDialog"}){
                    Method show=MainActivity.class.getDeclaredMethod(name);
                    show.setAccessible(true);show.invoke(main);
                    ViewGroup modal=(ViewGroup)read(main,"modalOverlay");
                    View surface=modal.getChildAt(0);
                    if(name.equals("showImportDialog"))surface=((ViewGroup)surface).getChildAt(0);
                    check(surface.getBackground() instanceof com.xingyu.music.ui.LabLiquidGlassDrawable,name+" live glass");
                    Method close=MainActivity.class.getDeclaredMethod("dismissModalNow");
                    close.setAccessible(true);close.invoke(main);
                }
                check(((ViewGroup)read(main,"busyOverlay")).getChildAt(0).getBackground() instanceof com.xingyu.music.ui.LabLiquidGlassDrawable,"busy glass");
                return null;
            });
            queue("abcde");
            ask("给我 3 首 R&B");done();
            preview("把这三首按顺序插在《轨迹》后面，别切歌",1);
            ui(()->{
                View card=card();
                String before=findText(card,"原来").getText().toString(),after=findText(card,"调整后").getText().toString();
                check(before.contains("#4 轨迹 · 乙")&&before.contains("#5 尾声")&&after.contains("#8 尾声")
                        &&after.contains("3 首"),"truthful before/after boundaries");
                check(!imeOpen()&&(Build.VERSION.SDK_INT<33||"LabLiquidGlassDrawable".equals(card.getBackground().getClass().getSimpleName())),
                        "same glass, no keyboard");
                return null;
            });
            queue("abcde");screenshot("v162-queue-preview.png");
            drag(true);ranks(4,5);queue("abcde");
            drag(false);ranks(5,4);queue("abcde");screenshot("v162-queue-reordered.png");
            click("确认排队");done();queue("abcdyxze");
            check("done".equals(task().optString("phase")),"applied exact drag order only after approval");
            preview(NAMED,0);click("取消");done();queue("abcdyxze");
            check(!"done".equals(task().optString("phase")),"cancel left order unchanged");
            preview(NAMED,0);
            main.agentQueueMove(4,5);queue("abcdxyze");
            click("确认排队");done();queue("abcdxyze");
            check(!"done".equals(task().optString("phase")),"stale preview refused after live change");
            ask("把《晚风》放到《晨光》后面");done();queue("abcydxze");
            check("done".equals(task().optString("phase")),"clear single move with no confirmation");
            ask("给我 5 首 R&B");done();
            check(((View)read(panel,"feedbackCard")).getBackground() instanceof com.xingyu.music.ui.LabLiquidGlassDrawable,
                    "feedback live glass");
            screenshot("v162-five.png");
            ask("把这五首加入接下来播放的歌单");done();
            check("done".equals(task().optString("phase")) && ids(main.agentQueueSnapshot()).equals("axyzuvbcde"),
                    "V171 displayed five next, no duplicates, no playlist");
            queue("axyzuvbcde");
            screenshot("v162-next.png");
            ask("给我 5 首 R&B");done();
            ask("把这六首加入接下来播放");done();
            check(!"done".equals(task().optString("phase")),"no silent partial batch");
            queue("axyzuvbcde");
            ask("给我 5 首 R&B");done();
            ask("把前两首放到队尾");done();queue("azuvbcdexy");
            ask("加入接下来播放");done();queue("axyzuvbcde");
            ask("给我 5 首 R&B");done();
            ask("收藏刚才推荐的第2首");done();
            check(ids(main.agentFavorites()).equals("y"),"favorite matches the displayed second track");
            ask("查看播放队列");done();
            check("done".equals(task().optString("phase")),"queue read");
            for(String prompt:List.of("看看后头排了啥","后面还会放什么歌？","接下来排了哪些歌","后面排着什么")){
                ask(prompt);done();
                check("done".equals(task().optString("phase"))&&task().toString().contains("核对播放队列")
                    &&task().toString().contains(prompt.substring(0,4)),"queue paraphrase "+prompt);
                queue("axyzuvbcde");
            }
            ask("现在播放的是什么歌");done();
            check("done".equals(task().optString("phase")),"current song read");
            for(String prompt:List.of("现在听的是哪首歌","这会儿唱的是哪一曲","此刻放的是啥歌","耳机里这会儿响的是啥")){
                ask(prompt);done();
                check("done".equals(task().optString("phase"))&&task().toString().contains("读取播放状态")&&task().toString().contains(prompt.substring(0,4)),"paraphrase "+prompt);
            }
            ask("查看我的歌单");done();
            check("done".equals(task().optString("phase"))&&main.agentPlaylists().isEmpty(),"playlist read, no creation");
            ask("设置十五分钟后暂停");done();
            check(main.agentPlaybackState().getLong("sleep_timer_remaining_ms")>870000L,"15 minute countdown");
            ask("取消睡眠定时");done();
            check(main.agentPlaybackState().getLong("sleep_timer_remaining_ms")==0,"cancel timer");
            queue("axyzuvbcde");
            ask("搜索歌曲《晨星》");done();
            check("done".equals(task().optString("phase")),"read-only search");
            ask("把第一首加入接下来播放");done();
            queue("asxyzuvbcde");
            ask("按我最近口味找 5 首 R&B，加入接下来播放。");done();
            queue("axyzuvsbcde");
            check("done".equals(task().optString("phase")),"single-turn discovery and placement");
            OfflineStore audio=new OfflineStore(c);
            List<Song> samples=List.of(new Song("local","first","测试一","甲","","",60000),
                    new Song("local","second","测试二","乙","","",60000));
            for(Song sample:samples)audio.putLocalCopy(sample,makeTone(c),"audio/wav");
            main.agentPlayQueue(samples,0);
            waitUntil(()->main.agentPlaybackState().optBoolean("playing")&&main.agentPlaybackState().optLong("position_ms")>100);
            for(String prompt:List.of("暂停","继续播放","下一首","上一首","暂停播放")){
                ask(prompt);done();
                JSONObject player=main.agentPlaybackState();
                check("done".equals(task().optString("phase"))&&
                      player.getBoolean("playing")==!prompt.startsWith("暂停")&&
                      player.getInt("queue_index")==("下一首".equals(prompt)?1:0),
                      prompt+" actual player state "+player.optInt("queue_index"));
            }
            out.putString("stream","\nPASS 162 queue editor\n"+report+"\n");
            out.putString("checks",report.toString());
            finish(Activity.RESULT_OK,out);
        }catch(Throwable e){
            String failure=Log.getStackTraceString(e);Log.e("V162Queue",report.toString(),e);
            out.putString("failure",failure);out.putString("stream","\nFAIL 162 queue editor: "+report+"\n"+failure);
            finish(Activity.RESULT_CANCELED,out);
        }
    }
    private File makeTone(Context c) throws Exception {
        int samples=16_000*60,bytes=samples*2;
        ByteBuffer b=ByteBuffer.allocate(44+bytes).order(ByteOrder.LITTLE_ENDIAN);
        b.put(new byte[]{'R','I','F','F'}).putInt(bytes+36).put(new byte[]{'W','A','V','E','f','m','t',' '});
        b.putInt(16).putShort((short)1).putShort((short)1).putInt(16000).putInt(32000).putShort((short)2).putShort((short)16);
        b.put(new byte[]{'d','a','t','a'}).putInt(bytes);
        for(int i=0;i<samples;i++)b.putShort((short)(3400*Math.sin(i*2*Math.PI*440/16000)));
        File f=new File(c.getFilesDir(),"qa-generated-440hz.wav");
        try(FileOutputStream out=new FileOutputStream(f)){out.write(b.array());}
        return f;
    }
    private static String ids(List<Song> items){
        StringBuilder result=new StringBuilder();for(Song song:items)result.append(song.sourceId);return result.toString();
    }
    private void queue(String ids)throws Exception{
        waitUntil(()->disk.load()!=null&&ids.equals(ids(disk.load().queue)));
        JSONObject actual=main.agentPlaybackState();
        check(ids.equals(ids(main.agentQueueSnapshot()))&&disk.load().index==0&&actual.getInt("queue_index")==0
                &&"正在播放".equals(actual.getJSONObject("song").getString("title"))&&!actual.getBoolean("playing")
                &&actual.getInt("play_mode")==0,"paused #1 live + persisted "+ids);
    }
    private JSONObject task()throws Exception{
        return new JSONObject(getTargetContext().getSharedPreferences("lunaxy_agent_state_v151",Context.MODE_PRIVATE)
                .getString("task","{}"));
    }
    private View card()throws Exception{return (View)read(panel,"choicePanel");}
    private boolean settled()throws Exception{
        View v=card();return v!=null&&v.isShown()&&v.getHeight()>0&&v.getClipBounds()==null
                &&(float)read(v,"revealFraction")>=.999f&&(int)read(main,"agentPendingTurns")==0;
    }
    private void preview(String prompt,int occurrence)throws Exception{
        ask(prompt);
        waitUntil(()->settled()&&byType(card(),ListView.class)!=null);
        ui(()->{
            ListView list=(ListView)byType(card(),ListView.class);
            check(list.getCount()==2&&String.valueOf(list.getItemAtPosition(occurrence)).contains(occurrence==0?"甲":"乙"),
                    "two real anchors, chose "+occurrence);
            list.performItemClick(list.getChildAt(occurrence),occurrence,list.getItemIdAtPosition(occurrence));
            return null;
        });
        click("确认选择");
        waitUntil(()->settled()&&findText(card(),"待播预览")!=null);
        check("waiting_confirmation".equals(task().optString("phase")),"preview awaits explicit order");
    }
    private static View handle(View view,String title){
        if(String.valueOf(view.getContentDescription()).startsWith("调整顺序："+title))return view;
        if(view instanceof ViewGroup group)for(int i=0;i<group.getChildCount();i++){
            View found=handle(group.getChildAt(i),title);if(found!=null)return found;
        }
        return null;
    }
    private void ranks(int x,int y)throws Exception{
        ui(()->{
            check(handle(card(),"星夜").getContentDescription().toString().contains("待播第 "+x+" 首")
                    &&handle(card(),"晚风").getContentDescription().toString().contains("待播第 "+y+" 首"),
                    "rank positions "+x+"/"+y);return null;
        });
    }
    private void drag(boolean cancel)throws Exception{
        // Dispatch through the same Android window hierarchy, not a direct adapter callback.
        int[] pos=ui(()->{
            Rect a=new Rect(),b=new Rect();
            check(handle(card(),"星夜").getGlobalVisibleRect(a)&&handle(card(),"晚风").getGlobalVisibleRect(b),
                    "drag handles visible");
            return new int[]{a.centerX(),a.centerY(),b.centerY()};
        });
        long down=SystemClock.uptimeMillis();
        for(int step=0;step<=5;step++){
            int action=step==0?MotionEvent.ACTION_DOWN:step<5?MotionEvent.ACTION_MOVE:
                    cancel?MotionEvent.ACTION_CANCEL:MotionEvent.ACTION_UP;
            float y=pos[1]+(pos[2]-pos[1])*Math.min(4,step)/4f;
            ui(()->{
                MotionEvent e=MotionEvent.obtain(down,SystemClock.uptimeMillis(),action,pos[0],y,0);
                e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
                try{main.getWindow().getDecorView().dispatchTouchEvent(e);}finally{e.recycle();}
                return null;
            });
            if(step==4)ranks(5,4);
            SystemClock.sleep(26);
        }
        SystemClock.sleep(360);
    }
    private void ask(String text)throws Exception{
        android.util.Log.i("V171","ask "+text);
        Bundle progress=new Bundle();progress.putString("stream","\nComposer: "+text+"\n");sendStatus(1,progress);
        ui(()->{panel.setInputText(text);View send=desc(panel,"发送给 Agent");
            check(send!=null&&send.performClick(),"composer submitted "+text);return null;});
    }
    private void click(String label)throws Exception{
        ui(()->{TextView v=findText(card(),label);
            check(v!=null&&v.isEnabled()&&v.performClick(),"clicked "+label);return null;});
    }
    private void done()throws Exception{
        waitUntil(()->card()==null&&(int)read(main,"agentPendingTurns")==0
                &&read(panel,"revealingAnswer")==null&&read(panel,"activeTrace")==null);
    }
    private void screenshot(String filename)throws Exception{
        SystemClock.sleep(300);Bitmap b=getUiAutomation().takeScreenshot();
        check(b!=null,"captured "+filename);
        try(FileOutputStream f=getTargetContext().openFileOutput(filename,0)){
            check(b.compress(Bitmap.CompressFormat.PNG,100,f),"saved screenshot");
        }finally{b.recycle();}
    }
    private boolean imeOpen(){WindowInsets wi=main.getWindow().getDecorView().getRootWindowInsets();return Build.VERSION.SDK_INT>=30&&wi!=null&&wi.isVisible(WindowInsets.Type.ime());}
    private static Field field(Object o,String name)throws Exception{Field f=o.getClass().getDeclaredField(name);f.setAccessible(true);return f;}
    private static Object read(Object o,String name)throws Exception{return field(o,name).get(o);}
    private <T>T ui(Callable<T> action)throws Exception{AtomicReference<T> v=new AtomicReference<>();AtomicReference<Throwable> t=new AtomicReference<>();runOnMainSync(()->{try{v.set(action.call());}catch(Throwable ex){t.set(ex);}});if(t.get()!=null)throw new AssertionError(t.get());return v.get();}
    private void waitUntil(Callable<Boolean> condition)throws Exception{long limit=SystemClock.elapsedRealtime()+40000;while(SystemClock.elapsedRealtime()<limit){if(Boolean.TRUE.equals(ui(condition)))return;SystemClock.sleep(80);}throw new AssertionError("timeout: "+report+" task="+task()+" queue="+ids(main.agentQueueSnapshot()));}
    private void check(boolean ok,String label){if(!ok)throw new AssertionError(label);report.append(label).append("; ");}
    private static View desc(View v,String desc){if(desc.contentEquals(v.getContentDescription()==null?"":v.getContentDescription()))return v;if(v instanceof ViewGroup g)for(int i=0;i<g.getChildCount();i++){View q=desc(g.getChildAt(i),desc);if(q!=null)return q;}return null;}
    private static View byType(View v,Class<?> type){if(type.isInstance(v))return v;if(v instanceof ViewGroup g)for(int i=0;i<g.getChildCount();i++){View q=byType(g.getChildAt(i),type);if(q!=null)return q;}return null;}
    private static TextView findText(View v,String text){if(v instanceof TextView t&&t.getText().toString().startsWith(text))return t;if(v instanceof ViewGroup g)for(int i=0;i<g.getChildCount();i++){TextView t=findText(g.getChildAt(i),text);if(t!=null)return t;}return null;}
}
