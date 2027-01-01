package com.xingyu.music.ambient;

import android.app.*;
import android.content.*;
import android.graphics.Bitmap;
import android.os.*;
import android.view.*;
import com.xingyu.music.AmbientActivity;
import com.xingyu.music.download.OfflineStore;
import com.xingyu.music.model.Song;
import com.xingyu.music.model.PlaybackSnapshot;
import com.xingyu.music.playback.PlaybackService;
import java.io.*;
import java.lang.reflect.Field;

public final class AmbientInstrumentation extends Instrumentation {
    private AmbientActivity activity;
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    @Override public void onStart(){
        Bundle result=new Bundle();
        try{
            Context ctx=getTargetContext();
            if(!ctx.getPackageName().equals("com.xingyu.music.ambient"))throw new AssertionError("package not isolated");
            File dir=new File(ctx.getFilesDir(),"qa-tone");dir.mkdirs();
            OfflineStore store=new OfflineStore(ctx);
            for(int i=0;i<2;i++){
                File file=new File(dir,"qa-tone-"+i+".mp3");
                try(InputStream in=getContext().getAssets().open("tone-"+i+".mp3");OutputStream out=new FileOutputStream(file)){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1)out.write(b,0,n);}
                store.putLocalCopy(new Song("local","ambient-qa-"+i,i==0?"Morning Light":"Blue Hour","Synthetic test tone","QA","",22000L),file,"audio/mpeg");
            }
            Intent intent=new Intent(ctx,AmbientActivity.class);intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);activity=(AmbientActivity)startActivitySync(intent);
            Thread.sleep(1100);waitForIdleSync();screenshot("home.png");
            Object hero=field(activity,"hero");View play=(View)field(hero,"play");View cover=(View)field(hero,"cover");View title=(View)field(hero,"title");View artist=(View)field(hero,"artist");
            PlaybackService service=null;
            for(int i=0;i<20&&service==null;i++){Thread.sleep(500);service=(PlaybackService)field(activity,"player");}
            if(service==null)throw new AssertionError("playback service not bound");
            tap(play);
            PlaybackSnapshot first=awaitPlaying(service,300);
            screenshot("after-play.png");
            if(!first.playing||first.positionMs<300)throw new AssertionError("actual local Media3 playback did not advance; song="+(first.song==null?"none":first.song.title)+" pos="+first.positionMs+" error="+first.error);
            long pos=first.positionMs;System.out.println("AMBIENT_LOCAL_PLAYBACK_PASS "+pos);
            tap(cover);Thread.sleep(800);waitForIdleSync();if((float)field(hero,"fraction")<.999f)throw new AssertionError("detail not reached");
            if(cover.getWidth()<220||field(hero,"title")!=title||field(hero,"artist")!=artist||field(hero,"play")!=play)throw new AssertionError("shared element geometry/identity");
            Bitmap bitmap=(Bitmap)field(cover,"bitmap");if(bitmap==null)throw new AssertionError("embedded cover was not decoded");
            screenshot("detail.png");
            View next=(View)field(hero,"next");tap(next);Thread.sleep(2000);waitForIdleSync();
            PlaybackSnapshot second=awaitPlaying(service,200);
            if(second.song==null||!second.playing||second.positionMs<200||second.song.key().equals(first.song.key()))throw new AssertionError("next track playback");
            screenshot("detail-next.png");
            View close=(View)field(hero,"close");tap(close);Thread.sleep(170);tap(cover);Thread.sleep(750);waitForIdleSync();
            if((float)field(hero,"fraction")<.999f)throw new AssertionError("rapid reverse");
            tap(play);Thread.sleep(300);waitForIdleSync();if(readSnapshot(service).playing)throw new AssertionError("pause");
            tap(close);Thread.sleep(700);waitForIdleSync();if((float)field(hero,"fraction")>.001f)throw new AssertionError("mini not restored");
            if(cover.getWidth()>160)throw new AssertionError("mini cover wrong");
            screenshot("mini.png");
            System.out.println("AMBIENT_HERO_PALETTE_PASS; 2 local test tracks, real media progress, pause, shared view identity, rapid reverse, separate package");
            result.putString("stream","\nAMBIENT_UI_PASS\n");finish(Activity.RESULT_OK,result);
        }catch(Throwable error){result.putString("stream","\nAMBIENT_UI_FAIL "+error+"\n"+android.util.Log.getStackTraceString(error));finish(Activity.RESULT_CANCELED,result);}
    }
    private PlaybackSnapshot readSnapshot(PlaybackService service){
        java.util.concurrent.atomic.AtomicReference<PlaybackSnapshot> state=new java.util.concurrent.atomic.AtomicReference<>();
        runOnMainSync(()->state.set(service.snapshot()));return state.get();
    }
    private PlaybackSnapshot awaitPlaying(PlaybackService service,long min)throws Exception{
        PlaybackSnapshot s=readSnapshot(service);
        for(int i=0;i<24&&(!s.playing||s.positionMs<min);i++){Thread.sleep(500);s=readSnapshot(service);}
        return s;
    }
    private Object field(Object o,String name)throws Exception{Field f=o.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(o);}
    private void tap(View v){int[] xy=new int[2];v.getLocationOnScreen(xy);float x=xy[0]+v.getWidth()/2f,y=xy[1]+v.getHeight()/2f;long now=SystemClock.uptimeMillis();sendPointerSync(MotionEvent.obtain(now,now,MotionEvent.ACTION_DOWN,x,y,0));sendPointerSync(MotionEvent.obtain(now,now+32,MotionEvent.ACTION_UP,x,y,0));}
    private void screenshot(String name)throws Exception{Bitmap b=getUiAutomation().takeScreenshot();File out=new File(getTargetContext().getFilesDir(),name);try(OutputStream os=new FileOutputStream(out)){b.compress(Bitmap.CompressFormat.PNG,100,os);}b.recycle();}
}
