package com.xingyu.music.update;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.widget.Toast;
public final class LabInstallReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c,Intent i){
        if(!LabUpdater.ACTION.equals(i.getAction())||!LabUpdater.PACKAGE.equals(c.getPackageName()))return;
        int status=i.getIntExtra(PackageInstaller.EXTRA_STATUS,PackageInstaller.STATUS_FAILURE);
        if(status==PackageInstaller.STATUS_PENDING_USER_ACTION){
            Intent confirmation=(Intent)i.getParcelableExtra(Intent.EXTRA_INTENT);
            if(confirmation!=null)try{confirmation.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);c.startActivity(confirmation);}
            catch(Exception e){Toast.makeText(c,"请返回应用重试系统安装确认",Toast.LENGTH_LONG).show();}
        }else if(status!=PackageInstaller.STATUS_SUCCESS)Toast.makeText(c,"Lab 安装未完成，旧版数据仍保留",Toast.LENGTH_LONG).show();
    }
}