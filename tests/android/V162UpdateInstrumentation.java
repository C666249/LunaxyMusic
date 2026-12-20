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

import java.net.URL;
import java.net.URLStreamHandler;
import java.net.HttpURLConnection;
import java.util.concurrent.atomic.AtomicInteger;

public final class V162UpdateInstrumentation extends Instrumentation {
    private MainActivity main;
    private final StringBuilder report=new StringBuilder();
    private final AtomicInteger requests=new AtomicInteger();
    private volatile String json;
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    @Override public void onStart(){
        Bundle out=new Bundle();
        try{
            Context c=getTargetContext();
            var p=c.getPackageManager().getPackageInfo(c.getPackageName(),android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES);
            byte[] hash=java.security.MessageDigest.getInstance("SHA-256").digest(p.signingInfo.getApkContentsSigners()[0].toByteArray());
            StringBuilder hex=new StringBuilder();for(byte b:hash)hex.append(String.format("%02x",b&255));
            JSONObject future=new JSONObject().put("packageName",c.getPackageName()).put("channel","stable")
                .put("sourceBranch","stable").put("sourceCommit","a".repeat(40)).put("sha256","b".repeat(64))
                .put("certificateSha256",hex.toString()).put("versionCode",1732).put("versionName","173-stable")
                .put("apkUrl","https://github.com/C666249/LunaxyMusic/releases/download/lunaxy-stable-1732/LunaxyMusic-Stable-1732.apk")
                .put("sizeBytes",10000000).put("releaseNotes","• 新版演示曲库\n• 支持实时排序");
            json=future.toString();
            URL.setURLStreamHandlerFactory(protocol->!"https".equals(protocol)?null:new URLStreamHandler(){
                protected java.net.URLConnection openConnection(URL url)throws java.io.IOException{
                    if(!url.toString().endsWith("lunaxy-stable-channel/stable-update.json"))throw new java.io.IOException("isolated test");
                    requests.incrementAndGet();
                    return new HttpURLConnection(url){
                        public boolean usingProxy(){return false;}
                        public void connect(){}
                        public void disconnect(){}
                        public int getResponseCode(){return 200;}
                        public java.io.InputStream getInputStream(){return new java.io.ByteArrayInputStream(json.getBytes(java.nio.charset.StandardCharsets.UTF_8));}
                    };
                }
            });
            c.getSharedPreferences("lunaxy_onboarding",0).edit().putBoolean("first_run_guide_v1_done",true).commit();
            ActivityMonitor monitor=addMonitor(MainActivity.class.getName(),null,false);
            c.startActivity(new Intent(c,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            main=(MainActivity)waitForMonitorWithTimeout(monitor,60000L);
            check(main!=null,"launch");
            waitUntil(()->button("本次跳过")!=null);
            check(ui(()->button("立即更新")!=null&&button("• 新版演示曲库")!=null&&modal().getChildAt(0).getBackground().getClass().getSimpleName().equals("LabLiquidGlassDrawable")),"light frost, notes and both actions");
            ui(()->button("本次跳过").performClick());
            SystemClock.sleep(1400);
            check(requests.get()==1&&ui(()->button("立即更新")==null),"skip for this foreground");
            reenter();
            waitUntil(()->button("本次跳过")!=null);
            check(requests.get()==2,"second foreground rechecks");
            ui(()->button("本次跳过").performClick());
            json=future.put("versionCode",1722).put("versionName","172-stable").put("apkUrl",future.getString("apkUrl").replace("1732","1722")).toString();
            reenter();waitUntil(()->requests.get()==3);SystemClock.sleep(900);
            check(ui(()->button("立即更新")==null&&!modal().isShown()),"current build quiet");
            json="{invalid";reenter();waitUntil(()->requests.get()==4);SystemClock.sleep(900);
            check(ui(()->!modal().isShown()),"invalid response quiet");
            out.putString("stream","PASS auto update "+report);finish(Activity.RESULT_OK,out);
        }catch(Throwable error){out.putString("stream","FAIL "+report+Log.getStackTraceString(error));finish(Activity.RESULT_CANCELED,out);}
    }
    private void reenter()throws Exception{
        ui(()->main.moveTaskToBack(true));waitUntil(()->!main.hasWindowFocus());SystemClock.sleep(1200);
        getTargetContext().startActivity(new Intent(getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_SINGLE_TOP));
        waitUntil(()->main.hasWindowFocus());
    }
    private ViewGroup modal()throws Exception{return (ViewGroup)read(main,"modalOverlay");}
    private TextView button(String text)throws Exception{return modal()==null?null:findText(modal(),text);}
    private static Field field(Object o,String name)throws Exception{Field f=o.getClass().getDeclaredField(name);f.setAccessible(true);return f;}
    private static Object read(Object o,String name)throws Exception{return field(o,name).get(o);}
    private <T>T ui(Callable<T> action)throws Exception{AtomicReference<T> v=new AtomicReference<>();AtomicReference<Throwable> t=new AtomicReference<>();runOnMainSync(()->{try{v.set(action.call());}catch(Throwable ex){t.set(ex);}});if(t.get()!=null)throw new AssertionError(t.get());return v.get();}
    private void waitUntil(Callable<Boolean> condition)throws Exception{long limit=SystemClock.elapsedRealtime()+40000;while(SystemClock.elapsedRealtime()<limit){if(Boolean.TRUE.equals(ui(condition)))return;SystemClock.sleep(80);}throw new AssertionError("timeout: "+report+" requests="+requests);}
    private void check(boolean ok,String label){if(!ok)throw new AssertionError(label);report.append(label).append("; ");}
    private static TextView findText(View v,String text){if(v instanceof TextView t&&t.getText().toString().startsWith(text))return t;if(v instanceof ViewGroup g)for(int i=0;i<g.getChildCount();i++){TextView t=findText(g.getChildAt(i),text);if(t!=null)return t;}return null;}
}
