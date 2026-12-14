package com.xingyu.music.qa;

import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;
import android.view.inputmethod.EditorInfo;
import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Log;
import com.xingyu.music.MainActivity;
import com.xingyu.music.data.QQMusicApi;
import com.xingyu.music.data.NeteaseApi;
import com.xingyu.music.data.KuwoMusicApi;
import com.xingyu.music.data.KugouMusicApi;
import com.xingyu.music.data.SearchRanker;
import com.xingyu.music.data.ExactTrackMatcher;
import com.xingyu.music.data.LxAudioProvider;
import com.xingyu.music.data.PlaybackTrace;
import com.xingyu.music.data.SourceHealthStore;
import com.xingyu.music.data.SourceCoordinator;
import com.xingyu.music.data.ResolverProvider;
import com.xingyu.music.data.PlaybackUrlStore;
import com.xingyu.music.download.OfflineStore;
import com.xingyu.music.model.Song;
import com.xingyu.music.model.SourceVariant;
import com.xingyu.music.data.AudioProvider;
import com.xingyu.music.data.AudioCandidate;
import java.util.concurrent.CountDownLatch;
import com.xingyu.music.playback.PlaybackService;
import java.io.File;
import java.io.FileOutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.lang.reflect.Field;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.json.JSONObject;

/** Cloud emulator QA. Generated PCM is the decoder control; online cases are
 * independent observations of the current candidate, not an availability guarantee. */
public final class PlaybackEvidenceInstrumentation extends Instrumentation {
    // Frozen ordered cumulative gates; the host independently checks every slot.
    private static final String[][] SONGS={
        {"我不配","周杰伦"}, {"轨迹","周杰伦"}, {"稻香","周杰伦"},
        {"遇见","孙燕姿"}, {"开始懂了","孙燕姿"},
        {"爱错","王力宏"}, {"大城小爱","王力宏"},
        {"小镇姑娘","陶喆"}, {"普通朋友","陶喆"}, {"江南","林俊杰"},
        {"晴天","周杰伦"}, {"开不了口","周杰伦"}, {"我不难过","孙燕姿"},
        {"落叶归根","王力宏"}, {"曹操","林俊杰"},
        {"园游会","周杰伦"}, {"我怀念的","孙燕姿"}, {"改变自己","王力宏"},
        {"一千年以后","林俊杰"}, {"背对背拥抱","林俊杰"}
    };
    private boolean searchUi;
    private View find(View v, String text) {
        if (!v.isShown()) return null;
        if (text==null && v instanceof EditText e && e.getImeOptions()==EditorInfo.IME_ACTION_SEARCH) return e;
        if (text!=null && v instanceof TextView t && text.contentEquals(t.getText())) return t;
        if (v instanceof ViewGroup g) for(int i=0;i<g.getChildCount();i++){
            View hit=find(g.getChildAt(i),text);
            if(hit!=null)return hit;
        }
        return null;
    }
    private void capture(String stage) {
        try(FileOutputStream out=getTargetContext().openFileOutput("qa-"+stage+".png",Context.MODE_PRIVATE)){
            var bitmap=getUiAutomation().takeScreenshot();
            if(bitmap==null || !bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out))
                note("capture_failed "+stage);
            if(bitmap!=null) bitmap.recycle();
        }catch(Exception ex){note("capture_failed "+stage);}
    }
    private void searchPage(String title,String artist) throws Exception {
        Field nav=MainActivity.class.getDeclaredField("navItems");
        nav.setAccessible(true);
        View tab=((View[])nav.get(main))[1];
        runOnMainSync(()->tab.performClick());
        SystemClock.sleep(1400);
        View root=main.getWindow().getDecorView();
        runOnMainSync(()->{
            EditText input=(EditText)find(root,null);
            if(input==null)throw new AssertionError("search input missing");
            input.setText(title+" "+artist);
            input.onEditorAction(EditorInfo.IME_ACTION_SEARCH);
        });
        Field pending=MainActivity.class.getDeclaredField("searchMetadataPending");
        pending.setAccessible(true);
        var visible=MainActivity.class.getDeclaredMethod("visibleSearchSongs");
        visible.setAccessible(true);
        Song[] selected={null};
        View[] row={null};
        for(int n=0;n<60 && row[0]==null;n++){
            SystemClock.sleep(400);
            runOnMainSync(()->{
                try{
                    if(pending.getBoolean(main))return;
                    for(Object o:(java.util.List<?>)visible.invoke(main)){
                        Song s=(Song)o;
                        if(!title.equals(s.title)||!artist.equals(s.artist)||s.durationMs<60000)continue;
                        View t=find(root,title);
                        if(t==null || !(t.getParent() instanceof ViewGroup labels))continue;
                        String subtitle=artist+(s.album.isEmpty()?"":"  ·  "+s.album);
                        if(find(labels,subtitle)==null || !(labels.getParent() instanceof View r) || !r.hasOnClickListeners())continue;
                        selected[0]=s;row[0]=r;
                        r.requestRectangleOnScreen(new android.graphics.Rect(0,0,r.getWidth(),r.getHeight()),true);
                        break;
                    }
                }catch(Exception e){throw new AssertionError(e);}
            });
        }
        SystemClock.sleep(500);
        capture("search");
        if(row[0]==null){note("ui_result "+title+" NO_EXACT_VISIBLE_ROW");return;}
        runOnMainSync(()->{
            if(!row[0].getGlobalVisibleRect(new android.graphics.Rect()) || !row[0].performClick())
                throw new AssertionError("row not clickable");
        });
        note("ui_row_click "+title+" "+artist+" album="+selected[0].album+" expected_ms="+selected[0].durationMs);
        boolean played=observeStarted(selected[0],82000L);
        capture("result");
        note("ui_result "+title+" "+(played?"PLAYING_AND_ADVANCING":outcome));
    }
    private int index;
    private MainActivity main;
    private PlaybackService player;
    private final StringBuilder report = new StringBuilder();
    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        searchUi="1".equals(args.getString("search_ui"));
        index=Integer.parseInt(args.getString("song_index","-1"));
        start();
    }
    @Override public void onStart() {
        Bundle out = new Bundle();
        try {
            Context c = getTargetContext();
            if (!("ranchu".equals(Build.HARDWARE) || "goldfish".equals(Build.HARDWARE))
                    || (c.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) == 0) throw new AssertionError("isolated debug emulator required");
            if(index<0 || index>SONGS.length)throw new AssertionError("invalid playback slot");
            if(index==0) {
                // No fixture runs before this point. Audit persistent storage before
                // starting the Activity; never clear production data or cooldowns.
                for(String store:List.of("source_health_v8","lunaxy_track_routes_v1",
                        "xingyu_playback_urls_v8","lunaxy_track_variants_v1"))
                    if(!c.getSharedPreferences(store,Context.MODE_PRIVATE).getAll().isEmpty())
                        throw new AssertionError("first slot requires a vacant emulator: "+store);
                note("online_start=EMPTY_HEALTH_ROUTES_URLS_VARIANTS");
                note("online_count="+SONGS.length);
            }
            c.getSharedPreferences("lunaxy_onboarding", Context.MODE_PRIVATE).edit().putBoolean("first_run_guide_v1_done",true).commit();
            ActivityMonitor monitor = addMonitor(MainActivity.class.getName(), null, false);
            c.startActivity(new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            main = (MainActivity) waitForMonitorWithTimeout(monitor, 45_000L);
            if (main == null) throw new AssertionError("startup");
            Field field = MainActivity.class.getDeclaredField("playback");
            field.setAccessible(true);
            long deadline = SystemClock.elapsedRealtime()+30_000L;
            while (player == null && SystemClock.elapsedRealtime() < deadline) {
                runOnMainSync(() -> { try { player = (PlaybackService) field.get(main); } catch (Exception e) { throw new AssertionError(e); } });
                SystemClock.sleep(200);
            }
            if (player == null) throw new AssertionError("PlaybackService not connected");
            if(searchUi) searchPage(SONGS[index][0],SONGS[index][1]);
            else if(index == SONGS.length) {
                // Terminal controls only. The fixed online cohort has already been
                // scored, even if it stopped at the first or second threshold.
                verifyWebViewDeadline(c);
                Song control = new Song("local","qa-tone", "QA 440 Hz PCM", "QA synthetic", "", "", 12000);
                File wav = makeTone(c);
                new OfflineStore(c).putLocalCopy(control,wav,"audio/wav");
                if (!observe(control,12_000L)) throw new AssertionError("Generated audio did not reach READY and advance");
                note("offline_control=PLAYING_AND_ADVANCING");
                verifyLoopback(c,wav);
            } else {
                probe(SONGS[index][0],SONGS[index][1]);
            }
            out.putString("stream","\n"+report);
            finish(Activity.RESULT_OK,out);
        } catch (Throwable t) {
            note("HARNESS_ERROR "+Log.getStackTraceString(t));
            out.putString("stream","\n"+report);
            finish(Activity.RESULT_CANCELED,out);
        }
    }
    // Controlled, offline timing probe in the real Android WebView. No catalog, URL
    // transport, or player success is inferred from these reserved .invalid strings.
    private void verifyWebViewDeadline(Context c) throws Exception {
        String id="qa-clock-"+SystemClock.elapsedRealtime();
        var dir=new File(c.getFilesDir(),"lx-source-stable-v14").toPath();
        Files.createDirectories(dir);
        var pin=dir.resolve(id+".js");
        String js="const api=globalThis.lx;"
                +"api.on('request',({info})=>new Promise(resolve=>setTimeout(()=>"
                +"resolve('https://qa.invalid/'+info.type),info.type==='320k'?1100:1700)));"
                +"setTimeout(()=>api.send('inited',{sources:{wy:{type:'music',"
                +"actions:['musicUrl'],qualitys:['320k','128k']}}}),1000);";
        Files.write(pin,js.getBytes(StandardCharsets.UTF_8),java.nio.file.StandardOpenOption.CREATE_NEW);
        var adapter=new LxAudioProvider(c,new ResolverProvider(id,"QA timing","","",0,false));
        Song song=new Song("wy","qa-time","clock","synthetic","","",120_000L);
        var variant=song.variant("wy");
        try {
            long start=SystemClock.elapsedRealtime();
            try {
                adapter.supportsPlatform(variant,250L);
                throw new AssertionError("late script init did not honor its short wait");
            }catch(java.util.concurrent.TimeoutException expected){
                note("init_budget_elapsed_ms="+(SystemClock.elapsedRealtime()-start));
            }
            if(!adapter.supportsPlatform(variant))throw new AssertionError("script did not finish warming");
            start=SystemClock.elapsedRealtime();
            try{
                adapter.resolve(variant,song,"320k",new PlaybackTrace(),250L);
                throw new AssertionError("late result escaped the shortened deadline");
            }catch(java.util.concurrent.TimeoutException expected){
                note("url_budget_elapsed_ms="+(SystemClock.elapsedRealtime()-start));
            }
            var next=adapter.resolve(variant,song,"128k",new PlaybackTrace(),5500L);
            if(!"https://qa.invalid/128k".equals(next.url))
                throw new AssertionError("late result was attributed to the next request");
            note("webview_clock_control=DEFER_WARM_AND_IGNORE_LATE_RESULT");
        }finally{
            adapter.destroy();
            Files.deleteIfExists(pin);
        }
    }
    private void verifyLoopback(Context c, File wav) throws Exception {
        byte[] audio=Files.readAllBytes(wav.toPath());
        AtomicInteger gets=new AtomicInteger(), denials=new AtomicInteger();
        try(ServerSocket listener=new ServerSocket(0,4,InetAddress.getByName("127.0.0.1"))){
            Thread server=new Thread(()->{
                while(!listener.isClosed()) try(Socket request=listener.accept()){
                    request.setSoTimeout(2500);
                    BufferedReader in=new BufferedReader(new InputStreamReader(request.getInputStream(), StandardCharsets.US_ASCII));
                    String first=in.readLine();
                    if(first==null)continue;
                    for(String line;(line=in.readLine())!=null&&!line.isEmpty();) { }
                    var bytes=request.getOutputStream();
                    if(first.startsWith("GET /deny/")){
                        String code=first.substring(10,13);
                        if(!List.of("401","403","429").contains(code))continue;
                        denials.incrementAndGet();
                        bytes.write(("HTTP/1.1 "+code+" Denied\r\nContent-Length: 0\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                        bytes.flush();
                        continue;
                    }
                    if(first.startsWith("GET "))gets.incrementAndGet();
                    bytes.write(("HTTP/1.1 200 OK\r\nContent-Type: audio/wav\r\nContent-Length: "+audio.length+"\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                    if(first.startsWith("GET "))bytes.write(audio);
                    bytes.flush();
                }catch(Exception ignored){ }
            },"qa-loopback-wave");
            server.setDaemon(true);server.start();
            verifyHttpDenials(c,"http://127.0.0.1:"+listener.getLocalPort(),denials,gets);
        }
    }

    // Runs after live probes. Exercise real Media3 HTTP status handling, using
    // only synthetic IDs and local audio with independent preferences and scripts.
    private void verifyHttpDenials(Context c,String base,AtomicInteger denied,AtomicInteger playable) throws Exception {
        String suffix="qa-media-"+SystemClock.elapsedRealtime();
        File dir=new File(c.getCacheDir(),suffix);
        var pins=new File(dir,"lx-source-stable-v14").toPath();
        Files.createDirectories(pins);
        for(String id:List.of("qdy","juhe","grass","flower","sixyin","ikun"))
            Files.write(pins.resolve(id+".js"),("// QA only; no network audio or URL callback.\n"
                    +"globalThis.lx.send('inited',{sources:{}});").getBytes(StandardCharsets.UTF_8));
        Context qa=new ContextWrapper(c) {
            @Override public Context getApplicationContext(){return this;}
            @Override public File getFilesDir(){return dir;}
            @Override public SharedPreferences getSharedPreferences(String name,int mode){
                return c.getSharedPreferences(suffix+"-"+name,mode);
            }
        };
        Field field=PlaybackService.class.getDeclaredField("sourceCoordinator");
        field.setAccessible(true);
        SourceCoordinator original=(SourceCoordinator)field.get(player);
        SourceCoordinator isolated=new SourceCoordinator(qa);
        var health=new SourceHealthStore(qa);
        var cache=new PlaybackUrlStore(qa);
        try {
            runOnMainSync(()->{try{field.set(player,isolated);}catch(Exception e){throw new AssertionError(e);}});
            // Use only the control coordinator and synthetic preferences. A real
            // 401/403/429 from the live gate cannot affect or be erased by this.
            Song cached=new Song("wy","qa-valid-128","QA HTTP 128k cache","QA synthetic","","",12000L);
            cache.put("wy",cached.sourceId,"128k",base+"/tone.wav","qdy","QA loopback");
            if(!observe(cached,12_000L)||playable.get()<1)
                throw new AssertionError("Known exact lower-quality route did not play over HTTP");
            String cacheTrace=player.diagnostics();
            if(!cacheTrace.contains("ready-cache")||!cacheTrace.contains("playback-ok")||cacheTrace.contains(" · score="))
                throw new AssertionError("Cache playback must not wait on a fresh provider");
            note("cache_control=HTTP_GET_READY_AND_ADVANCING");
            for(int code:new int[]{401,403,429}){
                String catalog=code==401?"wy":code==403?"kw":"kg";
                Song song=new Song(catalog,suffix+"-"+code,"QA access "+code,"synthetic","","",12000L);
                cache.put(catalog,song.sourceId,"320k",base+"/deny/"+code+".wav","qdy","QA deny");
                cache.put(catalog,song.sourceId,"128k",base+"/tone.wav","juhe","QA local");
                int before=denied.get(), old=playable.get();
                boolean advanced=observe(song,18_000L);
                String trace=player.diagnostics();
                note("synthetic_http="+code+" media3_denied_requests="+(denied.get()-before)
                        +" local_audio_requests="+(playable.get()-old));
                if(!advanced || denied.get()-before!=1 || playable.get()<=old
                        || !trace.contains("HTTP "+code) || !trace.contains("QA local")
                        || trace.contains("cache-stale") || trace.contains(" · score=")
                        || !health.cooling("qdy",catalog,"128k")
                        || health.cooling("qdy","tx","320k") != (code==429))
                    throw new AssertionError("restricted route mishandled "+code);
            }
            note("http_policy_control=DENY_SCOPE_AND_PLAY_AUTHORIZED_ALTERNATE");
            verifySuperseded(isolated,health,base,playable);
        } finally {
            runOnMainSync(()->{try{field.set(player,original);}catch(Exception e){throw new AssertionError(e);}});
            isolated.destroy();
        }
    }

    // Terminal, isolated check only; there are no external provider calls.
    // The provider deliberately fails late after interruption. Exercise the
    // production service's serial queue, cancellation fences and renderer.
    @SuppressWarnings("unchecked")
    private void verifySuperseded(SourceCoordinator isolated,SourceHealthStore health,
                                   String base,AtomicInteger playable) throws Exception {
        var entered=new CountDownLatch(1);
        var interrupted=new CountDownLatch(1);
        var release=new CountDownLatch(1);
        var ids=new java.util.concurrent.CopyOnWriteArrayList<String>();
        Field hubField=SourceCoordinator.class.getDeclaredField("providerHub");
        hubField.setAccessible(true);
        Object hub=hubField.get(isolated);
        Field providersField=hub.getClass().getDeclaredField("providers");
        providersField.setAccessible(true);
        List<AudioProvider> providers=(List<AudioProvider>)providersField.get(hub);
        for(AudioProvider p:providers)p.destroy();
        providers.clear();
        providers.add(new AudioProvider(){
            public String id(){return "switch-local";}
            public String label(){return "QA controlled delay";}
            public String type(){return "qa-controlled";}
            public int basePriority(String platform){return 1;}
            public boolean aggregate(){return false;}
            public boolean supports(SourceVariant v,String q){return true;}
            public AudioCandidate resolve(SourceVariant v,Song song,String q,PlaybackTrace tr)throws Exception{
                ids.add(v.sourceId);
                if("slow".equals(v.sourceId)){
                    entered.countDown();
                    try{release.await(8,TimeUnit.SECONDS);}
                    catch(InterruptedException expected){
                        interrupted.countDown();
                        release.await(8,TimeUnit.SECONDS);
                    }
                    throw new Exception("stale switch control: network failure");
                }
                return new AudioCandidate(base+"/tone.wav",q,id(),label(),type(),id(),
                        SourceHealthStore.routeKey(id(),v.source,q),v,1,1,"PROGRESSIVE","",0);
            }
            public void resetPinnedSource(){} public void recycle(){} public void destroy(){}
        });
        Song first=new Song("wy","slow","Old wait","QA synthetic","","",12000L);
        Song queued=new Song("wy","skip","Old queue","QA synthetic","","",12000L);
        Song last=new Song("wy","latest","Latest only","QA synthetic","","",12000L);
        int before=playable.get();
        try {
            runOnMainSync(()->player.playQueue(List.of(first),0));
            if(!entered.await(5,TimeUnit.SECONDS))throw new AssertionError("slow provider not reached");
            runOnMainSync(()->{
                player.playQueue(List.of(queued),0);
                player.playQueue(List.of(last),0);
            });
            if(!interrupted.await(2,TimeUnit.SECONDS))throw new AssertionError("obsolete wait not interrupted");
        } finally {release.countDown();}
        boolean advanced=observeStarted(last,12_000L);
        note("synthetic_switch="+ids+" local_audio_requests="+(playable.get()-before));
        if(!advanced || !ids.equals(List.of("slow","latest")) || playable.get()<=before
                || player.diagnostics().contains("stale switch") || health.totalFail("switch-local")!=0)
            throw new AssertionError("stale route affected the new song");
        note("switch_control=SKIP_QUEUED_AND_IGNORE_LATE_FAILURE");
    }

    private void probe(String title,String artist) throws Exception {
        String query=title+" "+artist;
        String[] providers={"tx","wy","kw","kg"};
        List<Callable<List<Song>>> requests=List.of(
                () -> new QQMusicApi().search(query,10), () -> new NeteaseApi().search(query,10),
                () -> new KuwoMusicApi().search(query,10), () -> new KugouMusicApi().search(query,10));
        Map<String,List<Song>> catalog=new LinkedHashMap<>();
        var pool=Executors.newFixedThreadPool(2);
        try {
            var jobs=pool.invokeAll(requests,24,TimeUnit.SECONDS);
            for(int i=0;i<jobs.size();i++){
                String source=providers[i];
                var job=jobs.get(i);
                if(job.isCancelled()){note("catalog_timeout "+source+" "+query);continue;}
                try{
                    List<Song> found=job.get();
                    catalog.put(source,found);
                    int exact=0;
                    for(Song s:found)if(title.equals(s.title)&&artist.equals(s.artist))exact++;
                    note("catalog "+source+" "+query+" results="+found.size()+" exact="+exact);
                }catch(java.util.concurrent.ExecutionException e){
                    note("catalog_error "+source+" "+query+" "+clean(String.valueOf(e.getCause())));
                }
            }
        }finally{pool.shutdownNow();}
        // One app-ranked exact recording per process. Never substitute a cover or another singer.
        for(Song candidate:SearchRanker.mergeAndRank(query,catalog,40)){
            if(!title.equals(candidate.title)||!artist.equals(candidate.artist)||candidate.durationMs<60_000L)continue;
            Song target=ExactTrackMatcher.sanitizeVariants(candidate);
            note("catalog_selected "+query+" sources="+target.sourceLabel()+" duration_ms="+target.durationMs);
            note("online_slot="+(index+1)+" target_key="+target.key());
            // Both the search result row and agentPlaySong delegate to the same
            // MainActivity.playPickedSong handler. This exercises the app entry
            // into PlaybackService rather than a synthetic direct player call.
            note("playback_entry=MainActivity.agentPlaySong_to_playPickedSong");
            runOnMainSync(() -> main.agentPlaySong(target));
            boolean played=observeStarted(target,82_000L);
            if(index==1 || index==2) capture("fixed");
            note("online_result "+query+" "+(played?"PLAYING_AND_ADVANCING":outcome));
            return;
        }
        note("online_result "+query+" EXACT_CATALOG_MATCH_NOT_FOUND");
    }
    // PlaybackSnapshot.durationMs may fall back to a catalog duration when
    // the renderer has none. Require the underlying Media3 player's duration
    // and playing state instead of treating that fallback as independent proof.
    private long liveDuration(Song expected) throws Exception {
        Field field=PlaybackService.class.getDeclaredField("player");
        field.setAccessible(true);
        Class<?> api=field.getType();
        var state=api.getMethod("getPlaybackState");
        int ready=api.getField("STATE_READY").getInt(null);
        var duration=api.getMethod("getDuration");
        var playing=api.getMethod("isPlaying");
        long[] read={-1L};
        runOnMainSync(()->{
            try {
                Object media=field.get(player);
                Song current=player.currentSong();
                if(media!=null && current!=null && current.key().equals(expected.key())
                        && ((Integer)state.invoke(media))==ready && (Boolean)playing.invoke(media))
                    read[0]=(Long)duration.invoke(media);
            } catch(ReflectiveOperationException e){ throw new AssertionError(e); }
        });
        return read[0];
    }
    private String outcome;
    private boolean observe(Song song,long timeout) throws Exception {
        runOnMainSync(() -> player.playQueue(List.of(song),0));
        return observeStarted(song,timeout);
    }
    private boolean observeStarted(Song song,long timeout) throws Exception {
        outcome="NOT_VERIFIED_TIMEOUT";
        long started=SystemClock.elapsedRealtime(), deadline = started+timeout, first = -1;
        long durationDeadline = -1;
        boolean firstWasProven = false;
        JSONObject actual = null;
        // The live app intentionally keeps only its last 36 lines. Snapshot
        // that window here so the start of a failed search is not lost. No
        // production retention or larger live ring buffer is required.
        var sampled = new LinkedHashSet<String>();
        boolean result = false;
        while (SystemClock.elapsedRealtime()<deadline) {
            actual = main.agentPlaybackState();
            JSONObject active=actual.optJSONObject("song");
            if (active!=null && song.key().equals(active.optString("key"))
                    && song.title.equals(active.optString("title")) && song.artist.equals(active.optString("artist"))) {
                String trace=player.diagnostics();
                for (String line:trace.split("\n")) if (sampled.size()<300) sampled.add(line);
                if(actual.has("error")){outcome="NOT_VERIFIED_ERROR";break;}
                boolean proven=trace.contains("playback-ok");
                boolean pending=trace.contains("route-pending");
                if(actual.optBoolean("playing") && (proven || pending)) {
                    long at=actual.optLong("position_ms");
                    if(first<0 || firstWasProven!=proven){
                        // A timeline can arrive after decoding starts. Always
                        // require a new full advance from the verified state.
                        first=at;firstWasProven=proven;durationDeadline=-1;
                    }
                    if(at-first>=900L){
                        if(index>=0 && index<SONGS.length) {
                            long duration=liveDuration(song);
                            long tolerance=Math.max(7000L,Math.min(12_000L,Math.round(song.durationMs*.03d)));
                            // Some containers expose an unknown duration briefly.
                            // No restart or replay: allow at most five more seconds of the
                            // same observation, never beyond the original slot deadline.
                            if(!proven || duration<=0 || (Math.abs(duration-song.durationMs)<=tolerance
                                    && actual.optLong("duration_ms",-1L)!=duration)) {
                                long now=SystemClock.elapsedRealtime();
                                if(durationDeadline<0) {
                                    durationDeadline=Math.min(deadline,now+5_000L);
                                    note("native_duration_pending_ms="+duration);
                                }
                                outcome="NOT_VERIFIED_MEDIA3_DURATION";
                                if(now<durationDeadline){
                                    SystemClock.sleep(Math.min(220L,durationDeadline-now));
                                    continue;
                                }
                                note("unverified_duration_ms="+duration);
                                break;
                            }
                            if(Math.abs(duration-song.durationMs)>tolerance){
                                outcome="NOT_VERIFIED_MEDIA3_DURATION";
                                note("unverified_duration_ms="+duration);
                                break;
                            }
                            note("media3_live_ready duration_ms="+duration);
                        }
                        if(!proven){outcome="NOT_VERIFIED_MEDIA3_DURATION";break;}
                        note("verified_progress "+song.title+" from_ms="+first+" to_ms="+at);
                        result=true;break;
                    }
                } else first=-1;
            }
            SystemClock.sleep(220);
        }
        note("PLAYBACK_STATE "+song.title+" elapsed_ms="+(SystemClock.elapsedRealtime()-started)+" "+clean(String.valueOf(actual)));
        for (String line:player.diagnostics().split("\n")) sampled.add(line);
        note("PLAYBACK_TRACE "+song.title+"\n"+clean(String.join("\n",sampled)));
        return result;
    }
    private File makeTone(Context c) throws Exception {
        int samples=16_000*12,bytes=samples*2;
        ByteBuffer b=ByteBuffer.allocate(44+bytes).order(ByteOrder.LITTLE_ENDIAN);
        b.put(new byte[]{'R','I','F','F'}).putInt(bytes+36).put(new byte[]{'W','A','V','E','f','m','t',' '});
        b.putInt(16).putShort((short)1).putShort((short)1).putInt(16000).putInt(32000).putShort((short)2).putShort((short)16);
        b.put(new byte[]{'d','a','t','a'}).putInt(bytes);
        for(int i=0;i<samples;i++)b.putShort((short)(3400*Math.sin(i*2*Math.PI*440/16000)));
        File f=new File(c.getFilesDir(),"qa-generated-440hz.wav");
        try(FileOutputStream out=new FileOutputStream(f)){out.write(b.array());}
        return f;
    }
    private static String clean(String s) {return s==null?"":s.replaceAll("https?://[^\\s]+","[url redacted]");}
    private void note(String s) { s=clean(s); report.append(s).append('\n'); Log.i("LunaxyPlayQA",s); }
}
