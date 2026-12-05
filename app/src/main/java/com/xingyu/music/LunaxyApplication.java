package com.xingyu.music;

import android.app.Application;
import com.xingyu.music.data.PortableBackup;

public final class LunaxyApplication extends Application {
    @Override public void onCreate() {
        super.onCreate();
        PortableBackup.applyPending(this);
    }
}
