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
    public static Response getNoBody(String url,Map<String,String> h) throws java.net.SocketTimeoutException {
        if(url.endsWith("/999"))throw new java.net.SocketTimeoutException();
        Response r=new Response();
        r.finalUrl=url;
        r.code=Integer.parseInt(url.substring(url.lastIndexOf('/')+1));
        return r;
    }
}''')

    # Execute the production Media3 failure policy in an isolated JVM host. The
    # service lifecycle, HTTP callback, local files and scheduler are controlled.
    put(d,'android/net/Uri.java','''package android.net; public class Uri {
        public static Uri parse(String s){return new Uri();}
        public String getHost(){return "qa.invalid";}
    }''')
    service=(MUSIC/'playback/PlaybackService.java').read_text()
    def snippet(start,end):
        a=service.index(start)
        return service[a:service.index(end,a)]
    handlers=snippet('    private void handlePlayerFailure(', '    /** False means this candidate')
    handlers+=snippet('    private static long cooldownForHttp(', '    private void restorePlaybackSession(')
    proof=snippet('    private boolean inspectReady()', '    /**\n     * READY proves')
    proof+=snippet('    private static boolean durationMatches(', '    private static long cooldownForHttp(')
    handlers+=proof
    put(d,'com/xingyu/music/data/PlayerFailureHost.java','''package com.xingyu.music.data;
import java.util.*;
import com.xingyu.music.model.Song;
import android.content.Context;
final class PlayerFailureHost {
    static final class InvalidResponseCodeException extends Exception {
        public final int responseCode;
        InvalidResponseCodeException(int code){super("Source error");responseCode=code;}
    }
    private boolean cacheRefreshUsed,currentOffline,preparing,offlineBypassForCurrent;
    private String lastError;
    private final PlaybackTrace trace=new PlaybackTrace();
    private final Set<String> failedRoutes=new HashSet<>();
    private final Set<Song> offlineStore=new HashSet<>();
    private final SourceCoordinator sourceCoordinator;
    private SourceCoordinator.Resolution currentResolution;
    private Song song=PlaybackRecoveryCases.ONE;
    // Only the Media3 error and the transport are controlled. The callback,
    // exclusion set, exact matching, matrix ordering and fallback are production.
    static final class PlaybackException extends Exception {
        static final int ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED=3003;
        final int errorCode;
        PlaybackException(int code,Throwable cause){super("source error",cause);errorCode=code;}
    }
    private boolean routeProven;
    private long candidateStartedAt;
    static class C { static final long TIME_UNSET=-9223372036854775807L; }
    private static final class NoAudio {
        void stop(){throw new AssertionError("offline");}
        void pause(){}
        long getDuration(){return 30_000L;}
    }
    private final NoAudio player=new NoAudio();
    private Song currentSong(){return song;}
    private void updateNotification(boolean b){}
    private void notifyState(){}
    private static String safeMessage(Throwable t){return String.valueOf(t.getMessage());}
    private void resolveCurrent(){
        try { currentResolution=sourceCoordinator.resolve(song,trace,failedRoutes); }
        catch(ResolverFailure done){currentResolution=null;}
        catch(Exception e){throw new AssertionError(e);}
    }
    PlayerFailureHost(Context c){sourceCoordinator=new SourceCoordinator(c);}
    void verifySibling(Context c,String kind)throws Exception{
        try{
            var second=PlaybackRecoveryCases.hit("wy","10",0,
                    kind.equals("wrong-artist")?"different artist":song.artist);
            song=song.withVariant(second);
            for(String id:PlaybackRecoveryCases.SOURCES)if(!id.equals("qdy"))
                for(String q:List.of("320k","128k"))failedRoutes.add(id+"|wy|"+q);
            resolveCurrent();
            PlaybackRecoveryCases.require(currentResolution!=null && "1".equals(currentResolution.variant.sourceId)
                    && "320k".equals(currentResolution.quality) && !currentResolution.fromCache,"sibling fixture");
            var first=currentResolution;
            LxSourceRuntime.variants.clear();
            Throwable cause=kind.startsWith("http-")?new InvalidResponseCodeException(Integer.parseInt(kind.substring(5))):null;
            if(kind.equals("duration"))PlaybackRecoveryCases.require(!inspectReady(),"short preview accepted");
            else handlePlayerFailure(new PlaybackException(kind.equals("transport")?2001:3003,cause));
            var got=LxSourceRuntime.variants;
            var h=new SourceHealthStore(c);
            PlaybackRecoveryCases.require(h.ok("qdy","wy","320k")==0,"rejected route marked ready");
            if(kind.startsWith("http-")&&!kind.equals("http-410")){
                PlaybackRecoveryCases.require(got.isEmpty() && currentResolution==null && h.cooling("qdy","wy","128k"),
                        "media denial escaped to alternate native ID: "+got);return;
            }
            if(kind.equals("transport")||kind.equals("wrong-artist")||kind.equals("http-410")){
                PlaybackRecoveryCases.require(got.equals(List.of("qdy|wy:1|128k")),"scope/identity changed: "+got);return;
            }
            PlaybackRecoveryCases.require(got.equals(List.of("qdy|wy:10|320k")) && currentResolution!=null
                    && currentResolution.variant.sourceId.equals("10"),"skipped eligible sibling: "+got);
            PlaybackRecoveryCases.require(failedRoutes.contains(first.routeKey+"#1") && !failedRoutes.contains(first.routeKey),
                    "non-isolated exclusion: "+failedRoutes);
            PlaybackRecoveryCases.require(h.peekLearningScore("qdy","wy","320k")==0f,"content penalized sibling IDs");
            handlePlayerFailure(new PlaybackException(3003,null));
            PlaybackRecoveryCases.require(got.equals(List.of("qdy|wy:10|320k","qdy|wy:1|128k")),
                    "error re-used rejected candidate: "+got);
            // A duplicate failure cannot create an unbounded resolve loop.
            currentResolution=first;
            handlePlayerFailure(new PlaybackException(3003,null));
            PlaybackRecoveryCases.require(got.size()==2 && currentResolution==null,"same rejected candidate rescheduled");
        }finally{sourceCoordinator.destroy();}
    }
    void verify(Context c,int code,boolean cached)throws Exception{
        if(cached)new PlaybackUrlStore(c).put("wy","1","320k","https://qa.invalid/200","qdy","QDY");
        for(String id:PlaybackRecoveryCases.SOURCES)if(!id.equals("qdy"))
            for(String q:List.of("320k","128k")) failedRoutes.add(id+"|wy|"+q);
        resolveCurrent();
        PlaybackRecoveryCases.require(currentResolution!=null && currentResolution.fromCache==cached
                && currentResolution.providerId.equals("qdy"),"fixture setup");
        LxSourceRuntime.calls.clear();
        handlePlayerFailure(new Exception("source failure",new InvalidResponseCodeException(code)));
        var h=new SourceHealthStore(c);
        if(code==401 || code==403 || code==429){
            PlaybackRecoveryCases.require(LxSourceRuntime.calls.isEmpty(),"restricted Media3 response was retried");
            PlaybackRecoveryCases.require(!cacheRefreshUsed,"denied URL consumed cache refresh");
            long remain=h.cooldownRemaining("qdy","wy","128k");
            long min=(code==429?20:5)*60_000L-2000L;
            PlaybackRecoveryCases.require(remain>=min,"missing cooldown "+remain);
            PlaybackRecoveryCases.require(h.cooling("qdy","kw","128k")==(code==429),"incorrect restriction scope");
        } else {
            PlaybackRecoveryCases.require(currentResolution!=null && !currentResolution.fromCache
                    && LxSourceRuntime.calls.size()==1,"missing legal continuation");
            if(cached) PlaybackRecoveryCases.require(cacheRefreshUsed&&currentResolution.quality.equals("320k"),
                    "expired cache should be refreshed once");
            else PlaybackRecoveryCases.require(currentResolution.quality.equals("128k"),"missed lower tier");
        }
    }
''' + handlers + '\n}\n')
    # Exercise the release handler under delayed timeline metadata.
    put(d,'com/xingyu/music/data/ReadyProofHost.java','''package com.xingyu.music.data;
import java.util.*;
import static com.xingyu.music.data.PlaybackRecoveryCases.require;
import com.xingyu.music.model.Song;
import android.content.Context;
final class ReadyProofHost {
    static class C { static final long TIME_UNSET=-9223372036854775807L; }
    static final class Renderer {
        boolean paused; long duration;
        long getDuration(){return duration;}
        void pause(){paused=true;}
    }
    private final Renderer player=new Renderer();
    private final Context context=new Context();
    private final SourceCoordinator sourceCoordinator=new SourceCoordinator(context);
    private final PlaybackTrace trace=new PlaybackTrace();
    private SourceCoordinator.Resolution currentResolution;
    private boolean routeProven;
    private long candidateStartedAt=System.currentTimeMillis();
    private Song currentSong(){return PlaybackRecoveryCases.ONE;}
    private int rejected;
    private void handlePlayerFailure(Throwable t){rejected++;currentResolution=null;}
    void verify(String kind)throws Exception{
        var h=new SourceHealthStore(context);
        var urls=new PlaybackUrlStore(context);
        try{
            LxSourceRuntime.mode="ok";
            currentResolution=sourceCoordinator.resolve(currentSong(),trace,Set.of());
            require(currentResolution.providerId.equals("qdy") && currentResolution.quality.equals("320k"),"proof fixture setup");
            if(!kind.startsWith("immediate")){
                player.duration=kind.equals("zero")?0:C.TIME_UNSET;
                inspectReady();
                require(!routeProven && rejected==0 && !player.paused,"unknown duration treated as proof or failure");
                require(h.ok("qdy","wy","320k")==0 && urls.get("wy","1","320k")==null,"unverified cache");
                if(kind.equals("superseded"))currentResolution=null;
            }
            boolean mismatch=kind.endsWith("short");
            player.duration=mismatch?30_000L:200_000L;
            inspectReady();inspectReady();
            boolean verified=!mismatch&&!kind.equals("superseded");
            require(rejected==(mismatch?1:0)&&player.paused==mismatch,"stale or wrong preview accepted");
            require(routeProven==verified && (urls.get("wy","1","320k")!=null)==verified,"cache promotion");
            require(h.ok("qdy","wy","320k")== (verified?1:0),"duplicate or missing READY");
        } finally {sourceCoordinator.destroy();}
    }
''' + proof + '\n}\n')
    # Execute actual scheduling, cancellation, worker and generation checks.
    # Main callbacks are queued and drained by this test, not by a real Looper.
    switches=snippet('    private final ExecutorService resolverExecutor', '    private final android.os.Handler main')
    switches+=snippet('    private static String friendlyResolveError(', '    private static String safeMessage(')
    switches+=snippet('    public void pause()', '    public void next()')
    switches+=snippet('    private void resetAttempts()', '    // Local visualizer')
    switches+=snippet('    private void resolveCurrent()', '    private void prepareOffline(')
    put(d,'com/xingyu/music/data/SwitchHost.java','''package com.xingyu.music.data;
import java.util.*;
import java.util.concurrent.*;
import com.xingyu.music.model.Song;
import android.content.Context;
import static com.xingyu.music.data.PlaybackRecoveryCases.require;
final class SwitchHost {
    static final class OfflineStore {
        static class Record { boolean exists(){return false;} }
        Record get(Song s){throw new AssertionError("no offline fixture");}
    }
    static class Player { static final int STATE_IDLE=1,STATE_READY=3; }
    static class NoRenderer {
        void stop(){} void resetVisuals(){} void pause(){} void play(){}
        int getPlaybackState(){return Player.STATE_IDLE;}
    }
    static class PlaybackNetworkGate { static void setBusy(Object c,boolean b,String s){} }
    static class Main {
        final Queue<Runnable> results=new ConcurrentLinkedQueue<>();
        void post(Runnable result){ results.add(result); }
        void drain(){ while(!results.isEmpty())results.remove().run(); }
    }
    private final Context context=new Context();
    private final SourceCoordinator sourceCoordinator=new SourceCoordinator(context);
    private final Main main=new Main();
    private final PlaybackTrace trace=new PlaybackTrace();
    private final Set<String> failedRoutes=new HashSet<>();
    private final Set<String> unavailableIds=new HashSet<>();
    private final NoRenderer player=new NoRenderer(),beatAudioProcessor=player;
    private OfflineStore offlineStore;
    private SourceCoordinator.Resolution currentResolution;
    private boolean destroyed,playbackRequested,offlineBypassForCurrent,immersiveListening;
    private boolean currentOffline,preparing,cacheRefreshUsed,routeProven;
    private long requestGeneration,immersiveTrackEpoch,candidateStartedAt;
    private String lastError;
    private Song song;
    private Song currentSong(){return song;}
    private void cancelFailureSkip(){} private void clearImmersiveDeadline(){}
    private void clearRestoredPosition(){} private void scheduleImmersiveDeadline(){}
    private void holdTransitionWakeLock(){} private void notifyState(){}
    private void updateNotification(boolean b){}
    private void prepareOffline(OfflineStore.Record r){throw new AssertionError("offline");}
    private void prepareResolved(SourceCoordinator.Resolution r){currentResolution=r;}
    private void ensureForeground(){} private void updateMediaSession(){}
    private void persistSessionState(boolean b){} private void releaseTransitionWakeLock(){}
    private static String safeMessage(Exception e){return e.getMessage();}
    private int consecutiveFailures;
    private void resetResolverFeedback(){}
    private ResolutionAttempt observeResolverAttempt(Song s,long request){return new ResolutionAttempt();}

    private void choose(Song target){song=target;resetAttempts();resolveCurrent();}
    void verifiedFailures(String kind)throws Exception {
        try{
            LxSourceRuntime.mode="notice-"+kind;
            Song target=PlaybackRecoveryCases.ONE;
            if(kind.equals("mixed")){
                var song=new ArrayList<com.xingyu.music.model.SourceVariant>();
                song.add(PlaybackRecoveryCases.exact("kw","one",target.artist,target.durationMs,true));
                song.add(PlaybackRecoveryCases.exact("wy","second",target.artist,target.durationMs,true));
                target=new Song(target.title,target.artist,"","",target.durationMs,song);
            }
            choose(target);
            resolverExecutor.submit(()->{}).get(3,TimeUnit.SECONDS);main.drain();
            require(lastError!=null&&currentResolution==null,"expected accurate failure");
            for(String n:List.of("401","403","404","410","429")){
                boolean actual=kind.endsWith(n)||(kind.equals("mixed")&&(n.equals("410")||n.equals("403")));
                require(lastError.contains(n)==actual,"incorrect observed status "+n+" : "+lastError);
            }
            require(!lastError.contains("已自动切换")&&!lastError.contains("https:")&&!lastError.contains("栈"),"misleading details");
            if(kind.equals("stack"))require(!friendlyResolveError(new Exception("parser.js:429:1")).contains("限流"),"stack converted to HTTP");
            if(kind.equals("blocked"))require(!friendlyResolveError(new Exception("block ip")).contains("已自动切换"),"fake switch");
            LxSourceRuntime.mode="ok";choose(PlaybackRecoveryCases.TWO);drainSelection();
        }finally{
            resolverExecutor.shutdownNow();immersiveResolverExecutor.shutdownNow();sourceCoordinator.destroy();
        }
    }
    private void drainSelection() throws Exception {
        resolverExecutor.submit(()->{}).get(3,TimeUnit.SECONDS);
        main.drain();
        require(currentResolution!=null && lastError==null,"selection lost: "+lastError);
    }
    void rendererHandoff(String kind)throws Exception{
        var anchor=PlaybackRecoveryCases.ONE;
        var ids=new ArrayList<com.xingyu.music.model.SourceVariant>();
        ids.add(PlaybackRecoveryCases.exact("wy","missing",anchor.artist,anchor.durationMs,true));
        ids.add(PlaybackRecoveryCases.exact("kw","unsupported",anchor.artist,anchor.durationMs,true));
        if(!kind.equals("lower"))
            ids.add(PlaybackRecoveryCases.exact("wy","second",anchor.artist,anchor.durationMs,true));
        Song track=new Song(anchor.title,anchor.artist,"","",anchor.durationMs,ids);
        try{
            LxSourceRuntime.mode="handoff-"+kind;
            choose(track);
            drainSelection();
            require(currentResolution.variant.sourceId.equals("unsupported"),"fixture did not reach renderer");
            // Media3 then rejects this other route. Simulate its normal route
            // exclusion, not a user-initiated replay or a fresh selection.
            failedRoutes.add(currentResolution.routeKey);
            if(kind.equals("cache")||kind.equals("fallback")){
                new PlaybackUrlStore(context).put("wy","missing","320k","https://qa.invalid/206","qdy","QDY");
                new TrackRouteStore(context).markReady(track.key(),"wy","320k",kind.equals("cache")?"qdy":"juhe","fixture");
            }
            currentResolution=null;
            resolveCurrent();
            drainSelection();
            String expected=kind.equals("lower")?"missing":"second";
            String quality=kind.equals("lower")?"128k":"320k";
            require(!currentResolution.fromCache && currentResolution.variant.sourceId.equals(expected)
                    && currentResolution.quality.equals(quality),"wrong follow-up or stale cache");
            String old="qdy|wy:missing|320k";
            if(kind.equals("reset")){
                LxSourceRuntime.mode="ok";
                choose(track);drainSelection();
                require(currentResolution.variant.sourceId.equals("missing")
                        && Collections.frequency(LxSourceRuntime.variants,old)==2,"manual replay inherited old miss");
            }else require(Collections.frequency(LxSourceRuntime.variants,old)==1,
                    "replayed rejected native variant after renderer error "+LxSourceRuntime.variants);
        }finally{
            resolverExecutor.shutdownNow();immersiveResolverExecutor.shutdownNow();sourceCoordinator.destroy();
        }
    }
    void verify(String mode)throws Exception{
        var entered=LxSourceRuntime.entered=new CountDownLatch(1);
        var interrupted=LxSourceRuntime.interrupted=new CountDownLatch(1);
        var release=LxSourceRuntime.release=new CountDownLatch(1);
        var requested=LxSourceRuntime.requested=new CopyOnWriteArrayList<String>();
        try {
            LxSourceRuntime.mode="superseded-"+mode;
            choose(PlaybackRecoveryCases.ONE);
            require(entered.await(2,TimeUnit.SECONDS),"initial route not reached");
            if(!mode.equals("block")){
                pause();
                if(mode.equals("resume"))resume();
                release.countDown();
                resolverExecutor.submit(()->{}).get(3,TimeUnit.SECONDS);
                main.drain();
                require(interrupted.getCount()==1 && requested.equals(List.of("1")),"active request reissued: "+requested);
                require(currentResolution!=null && currentResolution.variant.sourceId.equals("1") && lastError==null,
                        "live request was not prepared");
                require(playbackRequested==mode.equals("resume"),"pause/resume intent lost");
                return;
            }
            choose(PlaybackRecoveryCases.TWO);
            choose(new Song("wy","3","最终目标","测试艺术家","","",200000L));
            boolean stopped=interrupted.await(1200,TimeUnit.MILLISECONDS);
            release.countDown();
            resolverExecutor.submit(()->{}).get(3,TimeUnit.SECONDS); // barrier
            main.drain();
            require(stopped && requested.equals(List.of("1","3")),"obsolete route(s) ran: "+requested);
            require(currentResolution!=null && currentResolution.variant.sourceId.equals("3") && lastError==null,
                    "replacement lost");
            require(!trace.text().contains("resolver-fail") && new SourceHealthStore(context).totalFail("qdy")==0,
                    "late stale failure escaped to new song");
        } finally {
            release.countDown();
            resolverExecutor.shutdownNow(); immersiveResolverExecutor.shutdownNow();
            sourceCoordinator.destroy();
        }
    }
''' + switches + '\n}\n')
    classes = ('AudioProvider AudioCandidate AudioUrlProbe ResolutionAttempt ResolverFailure '
               'ResolverProvider TrackRouteStore SourceCoordinator SourceHealthStore TrackVariantStore TrackVariantEnricher '
               'PlaybackUrlStore PlaybackTrace SearchRanker ExactTrackMatcher AudioProviderHub LxAudioProvider '
               'SourceScriptStore').split()
    sources = [MUSIC/'data'/(n+'.java') for n in classes]
    sources += [MUSIC/'model'/(n+'.java') for n in ('Song','SourceVariant')]
    sources += [Path(__file__).with_name('PlaybackRecoveryCases.java')]
    run(d,sources,jar,'com.xingyu.music.data.PlaybackRecoveryCases')
