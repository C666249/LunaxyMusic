package com.xingyu.music.update;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.widget.Toast;
public final class LabInstallReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c,Intent i){
        if(!LabUpdater.action(c.getPackageName()).equals(i.getAction())) return;
        int status=i.getIntExtra(PackageInstaller.EXTRA_STATUS,PackageInstaller.STATUS_FAILURE);
        if(status==PackageInstaller.STATUS_PENDING_USER_ACTION){
            Intent confirmation=(Intent)i.getParcelableExtra(Intent.EXTRA_INTENT);
            if(confirmation!=null)try{confirmation.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);c.startActivity(confirmation);}
            catch(Exception e){LabUpdater.recordOutcome(c,"无法打开系统安装确认："+RangeApkDownload.describe(e));Toast.makeText(c,"请返回应用重试系统安装确认",Toast.LENGTH_LONG).show();}
            else if(confirmation==null){LabUpdater.recordOutcome(c,"系统未提供安装确认界面");Toast.makeText(c,"系统未提供安装确认界面",Toast.LENGTH_LONG).show();}
        }else if(status!=PackageInstaller.STATUS_SUCCESS){
            String detail=i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
            String reason="安装未完成（状态 "+status+"）"+(detail==null?"":"："+RangeApkDownload.describe(new Exception(detail)));
            LabUpdater.recordOutcome(c,reason);Toast.makeText(c,reason,Toast.LENGTH_LONG).show();
        }else LabUpdater.recordOutcome(c,"");
    }
}