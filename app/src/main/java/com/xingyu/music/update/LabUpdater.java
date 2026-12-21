package com.xingyu.music.update;

import android.app.Activity;
import android.app.PendingIntent;
import com.xingyu.music.MainActivity;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;
import android.provider.Settings;
import android.widget.Toast;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/** Signed self-update with separate manifests for the two package identities. */
public final class LabUpdater {
    static final String PACKAGE="com.xingyu.music.lab";
    static final String STABLE_PACKAGE = "com.xingyu.music";
    static String action(String packageName) { return packageName + ".UPDATE_RESULT"; }
    static final String RELEASES="https://github.com/C666249/LunaxyMusic/releases/download/";
    static final String MANIFEST=RELEASES+"lunaxy-lab-channel/lab-update.json";
    static final long MAX_APK=250L*1024*1024;
    private record Channel(String packageName, String id, String label, String manifest) {
        String apk(int code) {
            String title = "stable".equals(id) ? "Stable" : "Lab";
            return RELEASES + "lunaxy-" + id + "-" + code + "/LunaxyMusic-" + title + "-" + code + ".apk";
        }

        boolean goodVersion(int code, String name) {
            return "lab".equals(id) ? code >= 140203 && name.matches("140-lab\\.[0-9]+")
                    : code >= 1412 && name.matches("[0-9]+-stable");
        }
    }

    private static Channel channel(String installed) {
        if (PACKAGE.equals(installed)) return new Channel(PACKAGE, "lab", "Lab", MANIFEST);
        if (STABLE_PACKAGE.equals(installed)) return new Channel(STABLE_PACKAGE, "stable", "Stable",
                RELEASES + "lunaxy-stable-channel/stable-update.json");
        return null;
    }

    private static final AtomicBoolean busy=new AtomicBoolean();
    private static volatile LabUpdatePanel activePanel;
    private static final String UPDATE_STATE="lunaxy_update_diagnostics";
    static void recordOutcome(android.content.Context a,String reason){
        a.getSharedPreferences(UPDATE_STATE,0).edit().putString("last",reason==null?"":reason).apply();
    }
    private static String lastOutcome(android.content.Context a){return a.getSharedPreferences(UPDATE_STATE,0).getString("last","");}
    private LabUpdater(){}
    private static final android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
    private static int checkGeneration; // main thread only
    private static java.lang.ref.WeakReference<LabUpdatePanel> offer=new java.lang.ref.WeakReference<>(null);
    public static void checkAutomatically(MainActivity a,int visit){
        Channel selected=channel(a.getPackageName());
        LabUpdatePanel shown=offer.get();
        if(selected==null||!a.isUpdateVisit(visit)||busy.get()
                ||shown!=null&&shown.belongsTo(a)&&shown.isShowing())return;
        // Only download on explicit acceptance. A manual check supersedes this one.
        fetch(a,selected,null,visit,++checkGeneration);
    }
    private static void whenReady(MainActivity a,int visit,int generation,Runnable present){
        if(!a.isUpdateVisit(visit)||generation!=checkGeneration||busy.get())return;
        if(a.canPresentUpdate())present.run();
        else main.postDelayed(()->whenReady(a,visit,generation,present),400);
    }
    public static void check(MainActivity a){
        Channel selected = channel(a.getPackageName());
        if(selected==null)return;
        if(!busy.compareAndSet(false,true)){
            LabUpdatePanel running=activePanel;
            if(running!=null&&running.belongsTo(a)&&!running.isShowing())running.show();
            else if(running==null||!running.belongsTo(a))say(a,"上一轮更新正在检查或结束连接，请稍后重新打开");
            return;
        }
        LabUpdatePanel p = new LabUpdatePanel(a, "检查更新", "正在检查 " + selected.label + " 发布渠道…");
        p.addProgress(true);
        p.show();
        fetch(a,selected,p,0,++checkGeneration);
    }
    private static void fetch(MainActivity a,Channel selected,LabUpdatePanel p,int visit,int generation){
        new Thread(()->{
            try{
                if(p!=null)cleanup(a);
                JSONObject m=new JSONObject(readText(selected.manifest));
                PackageInfo old=a.getPackageManager().getPackageInfo(selected.packageName,signFlags());
                int code=m.getInt("versionCode"); String name=m.getString("versionName"),url=m.getString("apkUrl");
                String sha=m.getString("sha256").toLowerCase(Locale.ROOT),signer=m.getString("certificateSha256").toLowerCase(Locale.ROOT);
                long size=m.getLong("sizeBytes");
                if(!selected.packageName.equals(m.getString("packageName")) || !selected.id.equals(m.getString("channel"))
                    || !selected.id.equals(m.getString("sourceBranch"))
                    || !m.getString("sourceCommit").matches("[0-9a-f]{40}") || !selected.goodVersion(code, name)
                    || !url.equals(selected.apk(code))
                    ||!sha.matches("[0-9a-f]{64}")||!signer.matches("[0-9a-f]{64}")||size<=0||size>MAX_APK)throw new IOException("更新清单不合法");
                if(!signer.equals(cert(old)))throw new IOException("签名不同，禁止覆盖；请先迁移至固定签名版");
                if(code<=version(old)){if(p!=null)finish(a,p,"当前已是最新 " + selected.label + " 版本");return;}
                String notes=m.optString("releaseNotes","").trim();
                Runnable present=()->{
                    LabUpdatePanel prompt = new LabUpdatePanel(a, "发现 " + selected.label + " 新版本",
                            name+" · "+String.format(Locale.ROOT,"%.1f MB",size/1048576.0)+"\n保留原有应用数据。"
                            +(lastOutcome(a).isEmpty()?"":"\n上次更新："+lastOutcome(a)));
                    prompt.addReleaseNotes(notes.isEmpty()?"发布者未提供本版更新说明。":notes.substring(0,Math.min(1000,notes.length())));
                    prompt.actions("本次跳过",null,"立即更新",()->download(a,selected,code,name,url,sha,signer,size));
                    offer=new java.lang.ref.WeakReference<>(prompt);
                    prompt.show();
                };
                a.runOnUiThread(()->{
                    if(p==null){whenReady(a,visit,generation,present);return;}
                    boolean visible=p.isShowing();
                    p.dismiss();busy.set(false);
                    if(alive(a)&&visible)present.run();
                });
            }catch(Exception e){
                if(p==null){
                    android.util.Log.w("LunaxyUpdater","Automatic manifest unavailable: "+e.getClass().getSimpleName());
                    return;
                }
                String reason="检查失败："+RangeApkDownload.describe(e);recordOutcome(a,reason);
                a.runOnUiThread(()->{busy.set(false);if(alive(a)&&p.isShowing())p.failure(reason,()->check(a));else if(alive(a))say(a,reason);});
            }
        },"LabCheck").start();
    }
    private static void download(MainActivity a,Channel selected,int code,String name,String url,String sha,String signer,long size){
        if(!a.getPackageManager().canRequestPackageInstalls()){
            LabUpdatePanel permission = new LabUpdatePanel(a, "首次安装授权",
                    "允许 Lunaxy 安装未知来源应用，返回后再次检查更新。");
            permission.actions("取消",null,"去授权",()->{try{a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+selected.packageName)));}catch(Exception e){say(a,"请在系统设置授权");}});
            permission.show();
            return;
        }
        if(!busy.compareAndSet(false,true))return;
        AtomicBoolean cancel=new AtomicBoolean();
        LabUpdatePanel p=new LabUpdatePanel(a,"下载 "+name,"正在连接发布服务器");
        recordOutcome(a,"下载已启动，尚未收到结束回执；如果应用被系统终止，可重新检查并续传支持的分段。");
        activePanel=p;p.addProgress(false);p.addLanes();
        p.actions("暂停并保留",()->cancel.set(true),null,null);
        // Detaching the glass panel is NOT cancellation (navigation/theme/rotation may replace it).
        // Only explicit pause, or destruction of this Activity, stops this session.
        p.show();p.setProgress(0);
        new Thread(()->{
            int sid=-1;boolean committed=false;String failure=null;
            String stage="下载";PackageInstaller installer=a.getPackageManager().getPackageInstaller();
            File dir=new File(a.getCacheDir(),"lunaxy-update-"+sha);
            try{
                cleanup(a);
                pruneOtherVersions(a,dir);
                RangeApkDownload engine=new RangeApkDownload(dir,size,sha,
                    (start,end,range)->openRequest(url,range?"bytes="+start+"-"+end:null),
                    snapshot->a.runOnUiThread(()->{if(alive(a)&&!cancel.get())p.updateDownload(snapshot);}),
                    ()->cancel.get()||!alive(a));
                File apk=engine.fetch();
                stage="包名与签名校验";a.runOnUiThread(()->{if(alive(a)&&!cancel.get())p.stage("正在核验 APK 签名与版本");});
                PackageManager pm=a.getPackageManager();PackageInfo next=pm.getPackageArchiveInfo(apk.getAbsolutePath(),signFlags()),old=pm.getPackageInfo(selected.packageName,signFlags());
                if(next==null||!selected.packageName.equals(next.packageName)||version(next)!=code||!name.equals(next.versionName)||code<=version(old)||!signer.equals(cert(next))||!signer.equals(cert(old))){
                    RangeApkDownload.clear(dir);throw new IOException("APK 包名、版本或证书不匹配，已拒绝安装");
                }
                if(cancel.get()||!alive(a))throw new IOException("已暂停，分段缓存保留");
                stage="写入系统安装器";a.runOnUiThread(()->{if(alive(a)&&!cancel.get())p.stage("正在写入系统安装器");});
                PackageInstaller.SessionParams params=new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);params.setAppPackageName(selected.packageName);params.setSize(size);
                if(Build.VERSION.SDK_INT>=31)params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED);
                sid=installer.createSession(params);
                try(PackageInstaller.Session session=installer.openSession(sid)){
                    try(InputStream in=new FileInputStream(apk);OutputStream out=session.openWrite("base.apk",0,size)){
                        byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1){if(cancel.get()||!alive(a))throw new IOException("已暂停，分段缓存保留");out.write(b,0,n);}session.fsync(out);
                    }
                    if(cancel.get()||!alive(a))throw new IOException("已暂停，分段缓存保留");
                    Intent result=new Intent(a,LabInstallReceiver.class).setAction(action(selected.packageName));
                    int flags=PendingIntent.FLAG_UPDATE_CURRENT;if(Build.VERSION.SDK_INT>=31)flags|=PendingIntent.FLAG_MUTABLE;
                    recordOutcome(a,"安装包已校验，等待系统安装确认");
                    session.commit(PendingIntent.getBroadcast(a,sid,result,flags).getIntentSender());committed=true;
                }
                RangeApkDownload.clear(dir);
            }catch(Exception e){
                failure=(cancel.get()||!alive(a))?"已暂停，已下载分段保留":stage+"未完成："+RangeApkDownload.describe(e);
                recordOutcome(a,failure);
            }finally{
                if(!committed&&sid>=0)try{installer.abandonSession(sid);}catch(Exception ignored){}
                // Keep part files for the next attempt; discard only the assembled duplicate.
                new File(dir,"verified.apk").delete();
            }
            final String problem=failure;final boolean installed=committed;
            a.runOnUiThread(()->{
                activePanel=null;busy.set(false);
                if(!alive(a))return;
                if(installed){p.stage("下载与校验完成，等待系统安装确认");p.dismiss();say(a,"请在系统安装界面确认覆盖更新");}
                else if(p.isShowing())p.failure(problem==null?"更新未完成":problem,()->download(a,selected,code,name,url,sha,signer,size));
                else say(a,problem==null?"更新未完成，重新打开检查更新查看原因":problem);
            });
        },"LabDownload").start();
    }
    private static void pruneOtherVersions(Activity a,File keep){
        File[] dirs=a.getCacheDir().listFiles((d,n)->n.matches("lunaxy-update-[0-9a-f]{64}"));
        if(dirs!=null)for(File dir:dirs)if(!dir.equals(keep)&&dir.isDirectory())RangeApkDownload.clear(dir);
    }
    private static void cleanup(Activity a){File[] fs=a.getCacheDir().listFiles((d,n)->n.startsWith("lab-update-")&&n.endsWith(".apk"));if(fs!=null)for(File f:fs)f.delete();}
    private static boolean alive(Activity a){return !a.isFinishing()&&!a.isDestroyed();}
    private static void finish(Activity a,LabUpdatePanel p,String m){a.runOnUiThread(()->{p.dismiss();busy.set(false);if(alive(a))say(a,m);});}
    private static void say(Activity a,String s){Toast.makeText(a,s,Toast.LENGTH_LONG).show();}
    private static String msg(Exception e){return e.getMessage()==null?"网络或安装异常":e.getMessage();}
    private static int signFlags(){return Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES;}
    private static long version(PackageInfo p){return Build.VERSION.SDK_INT>=28?p.getLongVersionCode():p.versionCode;}
    private static String cert(PackageInfo p)throws Exception{Signature[] s=Build.VERSION.SDK_INT>=28?(p.signingInfo==null?null:p.signingInfo.getApkContentsSigners()):p.signatures;if(s==null||s.length!=1)throw new IOException("无法验证签名");return hex(MessageDigest.getInstance("SHA-256").digest(s[0].toByteArray()));}
    private static String hex(byte[] b){StringBuilder s=new StringBuilder();for(byte x:b)s.append(String.format(Locale.ROOT,"%02x",x&255));return s.toString();}
    private static String readText(String url)throws Exception{HttpURLConnection c=open(url);try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1){if(out.size()+n>65536)throw new IOException("清单过大");out.write(b,0,n);}return new String(out.toByteArray(),StandardCharsets.UTF_8);}finally{c.disconnect();}}
    private static HttpURLConnection open(String value)throws Exception{
        HttpURLConnection c=openRequest(value,null,true);
        int status=c.getResponseCode();
        if(status!=200){c.disconnect();throw new IOException(status==404?"此渠道暂未发布安装包":"HTTP "+status);}
        return c;
    }
    private static HttpURLConnection openRequest(String value,String range)throws Exception{
        return openRequest(value,range,false);
    }
    private static HttpURLConnection openRequest(String value,String range,boolean manifest)throws Exception{
        URL url=new URL(value);
        for(int i=0;i<7;i++){
            String host=url.getHost().toLowerCase(Locale.ROOT);
            if(!"https".equals(url.getProtocol())||url.getUserInfo()!=null||!(host.equals("github.com")||host.endsWith(".githubusercontent.com")))throw new IOException("不可信更新地址");
            HttpURLConnection c=(HttpURLConnection)url.openConnection();
            if(manifest)c.setUseCaches(false);
            c.setInstanceFollowRedirects(false);c.setConnectTimeout(15000);c.setReadTimeout(15000);
            c.setRequestProperty("User-Agent","Lunaxy-Stable-Updater");c.setRequestProperty("Cache-Control","no-cache");c.setRequestProperty("Accept-Encoding","identity");
            if(range!=null)c.setRequestProperty("Range",range);
            try{
                int status=c.getResponseCode();
                if(status>=300&&status<400){String next=c.getHeaderField("Location");c.disconnect();if(next==null)throw new IOException("重定向无效");url=new URL(url,next);continue;}
                return c;
            }catch(Exception e){c.disconnect();throw e;}
        }
        throw new IOException("重定向次数过多");
    }
}
