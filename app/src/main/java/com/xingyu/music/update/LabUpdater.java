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
    private LabUpdater(){}
    public static void check(MainActivity a){
        Channel selected = channel(a.getPackageName());
        if (selected == null || !busy.compareAndSet(false,true)) return;
        LabUpdatePanel p = new LabUpdatePanel(a, "检查更新", "正在检查 " + selected.label + " 发布渠道…");
        p.addProgress(true);
        p.show();
        new Thread(()->{
            try{
                cleanup(a);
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
                if(code<=version(old)){finish(a,p,"当前已是最新 " + selected.label + " 版本");return;}
                a.runOnUiThread(()->{
                    boolean visible = p.isShowing();
                    p.dismiss();busy.set(false);if(!alive(a)||!visible)return;
                    LabUpdatePanel prompt = new LabUpdatePanel(a, "发现 " + selected.label + " 新版本",
                            name+" · "+String.format(Locale.ROOT,"%.1f MB",size/1048576.0)+"\n保留原有应用数据。");
                    prompt.actions("稍后",null,"下载并安装",()->download(a,selected,code,name,url,sha,signer,size));
                    prompt.show();
                });
            }catch(Exception e){finish(a,p,"检查失败："+msg(e));}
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
        LabUpdatePanel p = new LabUpdatePanel(a, "下载 "+name, "正在下载并校验安装包");
        p.addProgress(false);
        p.actions("取消",()->cancel.set(true),null,null);
        p.cancelOnDismiss(() -> cancel.set(true));
        p.show();
        p.setProgress(0);
        new Thread(()->{
            File apk=null;int sid=-1;boolean committed=false;PackageInstaller installer=a.getPackageManager().getPackageInstaller();
            try{
                cleanup(a);apk=File.createTempFile("lab-update-",".apk",a.getCacheDir());
                MessageDigest md=MessageDigest.getInstance("SHA-256");long total=0;int prev=-1;
                long nextProgressAt = 0L;
                HttpURLConnection c=open(url);
                try(InputStream in=c.getInputStream();FileOutputStream out=new FileOutputStream(apk)){
                    byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1){
                        if(cancel.get())throw new IOException("已取消");total+=n;if(total>size||total>MAX_APK)throw new IOException("文件大小异常");
                        out.write(b,0,n);md.update(b,0,n);
                        int progress = UpdateDownloadProgress.inTenths(total, size);
                        long now = SystemClock.elapsedRealtime();
                        if (progress != prev && (now >= nextProgressAt || progress == UpdateDownloadProgress.COMPLETE)) {
                            prev = progress;
                            nextProgressAt = now + 80L;
                            a.runOnUiThread(() -> { if (alive(a) && !cancel.get()) p.setProgress(progress); });
                        }
                    }
                }finally{c.disconnect();}
                if(total!=size||!sha.equals(hex(md.digest())))throw new IOException("APK 完整性校验失败");
                PackageManager pm=a.getPackageManager();PackageInfo next=pm.getPackageArchiveInfo(apk.getAbsolutePath(),signFlags()),old=pm.getPackageInfo(selected.packageName,signFlags());
                if(next==null||!selected.packageName.equals(next.packageName)||version(next)!=code||!name.equals(next.versionName)||code<=version(old)||!signer.equals(cert(next))||!signer.equals(cert(old)))throw new IOException("APK 包名、版本或证书不匹配");
                if(cancel.get()||!alive(a))throw new IOException("已取消");
                PackageInstaller.SessionParams params=new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);params.setAppPackageName(selected.packageName);params.setSize(size);
                if(Build.VERSION.SDK_INT>=31)params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED);
                sid=installer.createSession(params);
                try(PackageInstaller.Session session=installer.openSession(sid)){
                    try(InputStream in=new FileInputStream(apk);OutputStream out=session.openWrite("base.apk",0,size)){
                        byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1){if(cancel.get())throw new IOException("已取消");out.write(b,0,n);}session.fsync(out);
                    }
                    if(cancel.get())throw new IOException("已取消");
                    apk.delete(); // System installer owns staged bytes; no public Downloads APK.
                    Intent result=new Intent(a,LabInstallReceiver.class).setAction(action(selected.packageName));
                    int flags=PendingIntent.FLAG_UPDATE_CURRENT;if(Build.VERSION.SDK_INT>=31)flags|=PendingIntent.FLAG_MUTABLE;
                    session.commit(PendingIntent.getBroadcast(a,sid,result,flags).getIntentSender());committed=true;
                }
                finish(a,p,"请在系统安装界面确认覆盖更新");
            }catch(Exception e){finish(a,p,"更新未完成："+msg(e));}
            finally{if(!committed&&sid>=0)try{installer.abandonSession(sid);}catch(Exception ignored){}if(apk!=null&&apk.exists())apk.delete();}
        },"LabDownload").start();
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
        URL url=new URL(value);
        for(int i=0;i<7;i++){
            String host=url.getHost().toLowerCase(Locale.ROOT);
            if(!"https".equals(url.getProtocol())||url.getUserInfo()!=null||!(host.equals("github.com")||host.endsWith(".githubusercontent.com")))throw new IOException("不可信更新地址");
            HttpURLConnection c=(HttpURLConnection)url.openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(15000);c.setReadTimeout(30000);c.setRequestProperty("User-Agent","Lunaxy-Lab-Updater");c.setRequestProperty("Cache-Control","no-cache");
            int status=c.getResponseCode();if(status>=300&&status<400){String next=c.getHeaderField("Location");c.disconnect();if(next==null)throw new IOException("重定向无效");url=new URL(url,next);continue;}
            if(status!=200){c.disconnect();throw new IOException(status==404?"此渠道暂未发布安装包":"HTTP "+status);}return c;
        }throw new IOException("重定向次数过多");
    }
}
