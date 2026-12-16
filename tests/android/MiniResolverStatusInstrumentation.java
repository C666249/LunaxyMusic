package com.xingyu.music.qa;
import android.app.*;
import android.content.*;
import android.os.*;
import android.graphics.*;
import android.view.*;
import android.widget.LinearLayout;
import android.util.Log;
import java.lang.reflect.*;
import java.util.*;
import java.io.*;
import com.xingyu.music.MainActivity;
import com.xingyu.music.data.LibraryStore;
import com.xingyu.music.model.Song;
public class MiniResolverStatusInstrumentation extends Instrumentation {
 MainActivity a;
 StringBuilder log=new StringBuilder();
 void report(String s){log.append(s).append("\n");}
 @Override public void onCreate(Bundle b){super.onCreate(b);start();}
 @Override public void onStart(){
 Bundle result=new Bundle();
 try{
 Context c=getTargetContext();
 c.getSharedPreferences("lunaxy_onboarding",0).edit().putBoolean("first_run_guide_v1_done",true).commit();
 c.getSharedPreferences("lunaxy_context_coach_v1",0).edit().putBoolean("starfield_studio_v2",true).putBoolean("playlist_export_v1",true).commit();
 var monitor=addMonitor(MainActivity.class.getName(),null,false);
 c.startActivity(new Intent(c,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
 a=(MainActivity)waitForMonitorWithTimeout(monitor,40000);
 if(a==null)throw new AssertionError("App did not start");
 SystemClock.sleep(3000);
 runOnMainSync(()->{set("tab",1);invoke("renderTab",new Class[]{});});
 SystemClock.sleep(1700);
 String[][] prompts={{"小镇姑娘","陶喆"},{"遇见","孙燕姿"},{"晴天","周杰伦"},{"落叶归根","王力宏"}};
 ArrayList<Song> live=new ArrayList<>();
 for(String[] query:prompts){
  runOnMainSync(()->{
   var view=(LinearLayout)get("activeSearchResultsHolder");
   if(view==null)throw new AssertionError("native search result container unavailable");
   invoke("performSearch",new Class[]{String.class,LinearLayout.class},query[0],view);
  });
  Song selected=null;
  for(int i=0;i<32;i++){
   SystemClock.sleep(450);
   Song[] found=new Song[1];
   runOnMainSync(()->{
    if(!query[0].equals(get("lastQuery")))return;
    for(Song song:new ArrayList<Song>((List<Song>)get("searchResults"))){
     if(query[0].equals(song.title)&&song.artist.contains(query[1])&&song.coverUrl.startsWith("https://")){found[0]=song;break;}
    }
   });
   if(found[0]!=null){selected=found[0];break;}
  }
  if(selected==null){report("catalog_miss "+query[0]);continue;}
  live.add(selected);
  SystemClock.sleep(2300);
  boolean cover=com.xingyu.music.ui.ImageLoader.peek(selected.coverUrl)!=null;
  report("catalog_exact "+selected.title+" / "+selected.artist+" / "+selected.source+" / "+selected.sourceId+" / "+android.net.Uri.parse(selected.coverUrl).getHost()+" / decodedArtwork="+cover);
  if(cover)shot(c,"mini-resolver-1"+live.size()+"-live-search.png");
 }
 if(live.isEmpty())throw new AssertionError("No live catalog results verified");
 LibraryStore library=(LibraryStore)get("store");
 for(int i=live.size()-1;i>=0;i--)library.addHistory(live.get(i));
 runOnMainSync(()->{set("tab",0);invoke("renderTab",new Class[]{});});
 SystemClock.sleep(2200);
 shot(c,"mini-resolver-20-live-home.png");
 report("live_home=SEEDED_RECENT_WITH_NATIVE_LOOKUP_RESULTS no_audio_played");
 result.putString("stream","\n"+log);finish(Activity.RESULT_OK,result);
 }catch(Throwable e){report(Log.getStackTraceString(e));result.putString("stream","\n"+log);finish(Activity.RESULT_CANCELED,result);}
 }
 Object get(String name){try{var f=MainActivity.class.getDeclaredField(name);f.setAccessible(true);return f.get(a);}catch(Exception e){throw new AssertionError(name,e);}}
 void set(String name,Object v){try{var f=MainActivity.class.getDeclaredField(name);f.setAccessible(true);f.set(a,v);}catch(Exception e){throw new AssertionError(name,e);}}
 void invoke(String name,Class[] p,Object... args){try{var m=MainActivity.class.getDeclaredMethod(name,p);m.setAccessible(true);m.invoke(a,args);}catch(Exception e){throw new AssertionError(name,e);}}
 void shot(Context c,String path)throws Exception{Bitmap b=getUiAutomation().takeScreenshot();if(b==null)throw new IOException("screenshot unavailable");try(var out=new FileOutputStream(new File(c.getFilesDir(),path))){b.compress(Bitmap.CompressFormat.PNG,100,out);}b.recycle();report("capture="+path);}
}
