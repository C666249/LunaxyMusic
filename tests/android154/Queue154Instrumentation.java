package com.xingyu.music.validation;
import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Log;
import com.xingyu.music.MainActivity;
import com.xingyu.music.agent.AgentToolRegistry;
import com.xingyu.music.data.LibraryStore;
import com.xingyu.music.data.PlaybackSessionStore;
import com.xingyu.music.model.Song;
import org.json.*;
import java.lang.reflect.*;
import java.util.*;

/** Standalone INSTRUMENTATION APK on a disposable emulator only; no target code/test hook.
 * Use against a fresh debug install. This test deliberately keeps audio paused. If network
 * playback or a live model is being tested, run that separately and report it separately.
 */
public final class Queue154Instrumentation extends Instrumentation {
    private int asserts;
    private MainActivity activity;
    private AgentToolRegistry registry;
    private final StringBuilder evidence=new StringBuilder();
    private static final String ART="Queue154 Fixture";
    @Override public void onCreate(Bundle options){super.onCreate(options);start();}
    @Override public void onStart(){
        Bundle out=new Bundle();try{
            Context ctx=getTargetContext();
            boolean emu=(Build.FINGERPRINT.contains("emulator")||Build.HARDWARE.contains("ranchu")||Build.HARDWARE.contains("goldfish")||Build.PRODUCT.startsWith("sdk"));
            ck(emu&&(ctx.getApplicationInfo().flags&ApplicationInfo.FLAG_DEBUGGABLE)!=0,"disposable debug emulator required");
            PlaybackSessionStore disk=new PlaybackSessionStore(ctx);LibraryStore library=new LibraryStore(ctx);
            ck(disk.load()==null&&library.favorites().isEmpty(),"refusing to replace a non-empty install; use a fresh disposable emulator");
            List<Song> initial=new ArrayList<>();for(String s:List.of("A","B","C","D","E","F","G"))initial.add(track(s,ART));
            initial.add(track("D",ART+" 2"));
            ck(disk.save(initial,2,1200,180000,true),"fixture queue not persisted");
            library.setFavoriteOrder(List.of(track("X",ART),track("Y",ART)));
            ctx.getSharedPreferences("lunaxy_onboarding",Context.MODE_PRIVATE).edit().putBoolean("first_run_guide_v1_done",true).commit();
            Intent intent=new Intent(ctx,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ActivityMonitor monitor=addMonitor(MainActivity.class.getName(),null,false);
            ctx.startActivity(intent);
            activity=(MainActivity)waitForMonitorWithTimeout(monitor,60000L);
            if(activity==null)throw new AssertionError("MainActivity did not launch");
            long deadline=SystemClock.elapsedRealtime()+90000;
            boolean connected=false;
            do{
                try{connected=onMain(()->activity.agentPlaybackState()).optBoolean("connected");}
                catch(IllegalStateException warmupDelay){/* a read during the first startup frame; no write */}
                if(connected)break;
                SystemClock.sleep(250);
            }while(SystemClock.elapsedRealtime()<deadline);
            ck(connected,"MainActivity did not bind native PlaybackService");
            registry=new AgentToolRegistry(ctx,activity);
            layout("ABCDEFGD",3);evidence.append("Android ").append(Build.VERSION.SDK_INT).append(" restored paused C at #3.\n");
            String g="把这两首加进播放队列，排在接下来的第三首";
            begin(g);queue();JSONObject args=xy().put("position","next"); // deliberately wrong provider default
            JSONObject r=perform("add_to_queue",args);ok(r);
            ck(r.getInt("first_track_number")==6&&r.getInt("last_track_number")==7&&r.getInt("first_upcoming_number")==3,r.toString());
            layout("ABCDEXYFGD",3);evidence.append("Verified X,Y at absolute #6–7/upcoming #3–4; same paused C.\n");
            ok(perform("undo_last_music_action",new JSONObject()));layout("ABCDEFGD",3);
            begin("把队列第2首放到第5首");JSONArray q=queue();
            r=perform("add_to_queue",new JSONObject().put("song_refs",new JSONArray().put(q.getJSONObject(1).getString("song_ref"))).put("position","end"));ok(r);
            layout("ACDEBFGD",2);ck(r.getInt("added_count")==0,"duplicate instead of relocating");
            ok(perform("undo_last_music_action",new JSONObject()));layout("ABCDEFGD",3);evidence.append("Real queue relocation preserved active C and undo restored original index.\n");
            g="把这两首加入《D》之后";begin(g);queue();args=xy();r=perform("add_to_queue",args);
            ck(r.optString("status").equals("not_executed")&&r.optString("choice_kind").equals("queue_anchor"),r.toString());layout("ABCDEFGD",3);
            JSONArray options=r.getJSONArray("options"),base=r.getJSONArray("choice_queue");ck(options.length()==2,"missing track occurrences");
            JSONObject second=options.getJSONObject(1);
            JSONObject expected=(JSONObject)invoke("expectedConfirmedQueueAnchor",new Class<?>[]{JSONObject.class,JSONObject.class,String.class,JSONArray.class},args,second,g,base);
            ck(expected.has("id"),"no expected post-state");
            ok((JSONObject)invoke("confirmedQueueAnchor",new Class<?>[]{JSONObject.class,JSONObject.class,String.class,JSONArray.class},args,second,g,base));
            layout("ABCDEFGDXY",3);ck(disk.load().queue.size()==10&&disk.load().index==2,"native queue readback did not persist");
            JSONObject twice=(JSONObject)invoke("confirmedQueueAnchor",new Class<?>[]{JSONObject.class,JSONObject.class,String.class,JSONArray.class},args,second,g,base);
            ck("not_executed".equals(twice.optString("status")),twice.toString());layout("ABCDEFGDXY",3);
            ok(perform("undo_last_music_action",new JSONObject()));layout("ABCDEFGD",3);
            evidence.append("Native duplicate-anchor choice #8 = second D, no pre-write, one write, exact undo; actual session persisted.\n");
            out.putString("stream","\nPASS native Android queue: "+asserts+" assertions\n"+evidence);finish(Activity.RESULT_OK,out);
        }catch(Throwable error){
            Log.e("Queue154","Runner failed",error);out.putString("stream","\nFAIL native Android queue after "+asserts+" assertions: "+Log.getStackTraceString(error));finish(Activity.RESULT_CANCELED,out);
        }
    }
    private void ck(boolean ok,String msg){asserts++;if(!ok)throw new AssertionError(msg);}
    private void ok(JSONObject r){ck(r.optBoolean("verified")&&r.optBoolean("success"),r.toString());}
    private static Song track(String t,String artist){return new Song("wy","fixture-"+t+"-"+artist,t,artist,"fixture","",180000L);}
    private Object invoke(String method,Class<?>[] types,Object... args)throws Exception {
        Method m=AgentToolRegistry.class.getDeclaredMethod(method,types);m.setAccessible(true);return onMain(()->m.invoke(registry,args));
    }
    private void begin(String goal)throws Exception{invoke("beginMusicTurn",new Class<?>[]{String.class},goal);}
    private JSONObject perform(String tool,JSONObject args)throws Exception{return onMain(()->new JSONObject(registry.execute(tool,args)));}
    // Isolate real player mutation semantics from a heavily loaded emulator's cross-thread
    // deadline; the separate runtime and composer replays still exercise the worker bridge.
    private <T>T onMain(java.util.concurrent.Callable<T> action)throws Exception{
        java.util.concurrent.atomic.AtomicReference<T> result=new java.util.concurrent.atomic.AtomicReference<>();
        java.util.concurrent.atomic.AtomicReference<Throwable> error=new java.util.concurrent.atomic.AtomicReference<>();
        runOnMainSync(()->{try{result.set(action.call());}catch(Throwable t){error.set(t);}});
        if(error.get()!=null)throw new AssertionError(error.get());
        return result.get();
    }
    private JSONArray queue()throws Exception{
        JSONObject result=perform("get_play_queue",new JSONObject());
        for(int i=0;i<4&&!result.optBoolean("success")&&result.optString("error").contains("超时");i++){
            SystemClock.sleep(250);
            result=perform("get_play_queue",new JSONObject());
        }
        ck(result.optBoolean("success"),"queue read failed: "+result);
        return result.getJSONArray("queue");
    }
    private JSONObject xy()throws Exception{
        JSONArray rows=perform("get_favorites",new JSONObject()).getJSONArray("tracks");
        return new JSONObject().put("song_refs",new JSONArray().put(rows.getJSONObject(0).getString("song_ref")).put(rows.getJSONObject(1).getString("song_ref")));
    }
    private void layout(String expected,int current)throws Exception{
        List<Song> tracks=onMain(()->activity.agentQueueSnapshot());StringBuilder order=new StringBuilder();for(Song track:tracks)order.append(track.title);
        ck(expected.equals(order.toString()),"actual="+order+" expected="+expected);
        JSONObject state=onMain(()->activity.agentPlaybackState());ck(state.optInt("queue_index")==current-1,"wrong playhead "+state);
        ck("C".equals(state.getJSONObject("song").getString("title"))&&!state.getBoolean("playing"),"playback disturbed "+state);
    }
}
