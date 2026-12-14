"""Production route selection & cache, controlled LX/HTTP and Android preferences.
Uses the existing pinned org.json artifact. No WebView, audio or live provider claims.
"""
from pathlib import Path
from tempfile import TemporaryDirectory
from v152_registry_fixture import MUSIC, fixture, put, run


with TemporaryDirectory() as wd:
    d = Path(wd)
    _, jar = fixture(d)
    put(d, 'android/content/Context.java', r'''package android.content;
import java.util.*;
import java.io.File;
public class Context {
    public static final int MODE_PRIVATE = 0;
    public Context getApplicationContext(){return this;}
    private final Map<String,SharedPreferences> stores = new HashMap<>();
    public SharedPreferences getSharedPreferences(String name,int mode){
        return stores.computeIfAbsent(name,x->new SharedPreferences());
    }
    public File files;
    public File getFilesDir(){if(files == null)throw new AssertionError("Unexpected file IO");return files;}
    public static final class Assets {
        public java.io.InputStream open(String path){throw new AssertionError("Unexpected asset IO");}
    }
    public Assets getAssets(){return new Assets();}
}''')
    put(d, 'android/content/SharedPreferences.java', r'''package android.content;
import java.util.*;
public class SharedPreferences {
    private final Map<String,Object> data = new HashMap<>();
    public Map<String,?> getAll(){return new HashMap<>(data);}
    public String getString(String key,String def){return (String)data.getOrDefault(key,def);}
    public int getInt(String key,int def){return (int)data.getOrDefault(key,def);}
    public long getLong(String key,long def){return (long)data.getOrDefault(key,def);}
    public float getFloat(String key,float def){return (float)data.getOrDefault(key,def);}
    public Editor edit(){return new Editor();}
    public class Editor {
        public Editor putString(String k,String v){data.put(k,v);return this;}
        public Editor putInt(String k,int v){data.put(k,v);return this;}
        public Editor putLong(String k,long v){data.put(k,v);return this;}
        public Editor putFloat(String k,float v){data.put(k,v);return this;}
        public Editor remove(String k){data.remove(k);return this;}
        public Editor clear(){data.clear();return this;}
        public void apply(){}
    }
}''')
    put(d, 'com/xingyu/music/data/Http.java', r'''package com.xingyu.music.data;
import java.util.Map;
public class Http {
    public static class Response {
        public int code;
        public String body="", finalUrl="";
        public Map<String,String> headers=Map.of("Content-Type","audio/mpeg");
    }
    public static Response get(String s,Map<String,String> h,int a,int b){
        throw new AssertionError("Unexpected network IO");
    }
    public static Response getNoBody(String url,Map<String,String> h){
        Response r=new Response();
        r.finalUrl=url;
        r.code=Integer.parseInt(url.substring(url.lastIndexOf('/')+1));
        return r;
    }
}''')
    classes = ('AudioProvider AudioCandidate AudioUrlProbe ResolutionAttempt ResolverFailure '
               'ResolverProvider TrackRouteStore SourceCoordinator SourceHealthStore TrackVariantStore '
               'PlaybackUrlStore PlaybackTrace ExactTrackMatcher AudioProviderHub LxAudioProvider '
               'SourceScriptStore').split()
    sources = [MUSIC/'data'/(n+'.java') for n in classes]
    sources += [MUSIC/'model'/(n+'.java') for n in ('Song','SourceVariant')]
    sources += [Path(__file__).with_name('PlaybackRecoveryCases.java')]
    run(d,sources,jar,'com.xingyu.music.data.PlaybackRecoveryCases')
