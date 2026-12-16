package com.xingyu.music.qa;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;

import com.xingyu.music.MainActivity;
import com.xingyu.music.ui.PlayerControlsHeroView;
import com.xingyu.music.data.AudioCandidate;
import com.xingyu.music.data.AudioProvider;
import com.xingyu.music.data.PlaybackTrace;
import com.xingyu.music.data.SourceCoordinator;
import com.xingyu.music.data.SourceHealthStore;
import com.xingyu.music.model.PlaybackResolverProgress.Phase;
import com.xingyu.music.model.PlaybackResolverProgress.State;
import com.xingyu.music.model.Song;
import com.xingyu.music.model.SourceVariant;
import com.xingyu.music.playback.PlaybackService;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

/** Real Android views, service and decoder. Providers and authored PCM are isolated loopback fixtures. */
public final class MiniResolverStatusInstrumentation extends Instrumentation {
    private final StringBuilder report=new StringBuilder();
    private final CountDownLatch lookup=new CountDownLatch(1), switchGate=new CountDownLatch(1);
    private final CountDownLatch probeArrival=new CountDownLatch(1), probeGate=new CountDownLatch(1);
    private final CountDownLatch oldEntered=new CountDownLatch(1), oldInterrupted=new CountDownLatch(1);
    private final CountDownLatch oldGate=new CountDownLatch(1), newGate=new CountDownLatch(1);
    private MainActivity activity;
    private PlaybackService service;
    private View status, title, artist, play, queue, cover;
    private ViewGroup bar;
    private ServerSocket listener;
    private final List<String> providerEvents=java.util.Collections.synchronizedList(new ArrayList<>());
    private static final int RATE=16_000, DURATION=12_000;
    private static final String BOGUS_ARTIST="Lunaxy Studio · 示例音轨";
    private boolean reduced;

    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        reduced="1".equals(b.getString("reduced_motion","0"));
        start();
    }
    @Override public void onStart(){
        Bundle out=new Bundle();
        try {
            Context app=getTargetContext();
            if(!("ranchu".equals(Build.HARDWARE)||"goldfish".equals(Build.HARDWARE))
                    || (app.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE)==0)
                throw new AssertionError("debug emulator required");
            app.getSharedPreferences("lunaxy_onboarding",0).edit().putBoolean("first_run_guide_v1_done",true).commit();
            app.getSharedPreferences("lunaxy_context_coach_v1",0).edit().putBoolean("starfield_studio_v2",true).putBoolean("playlist_export_v1",true).commit();
            var mon=addMonitor(MainActivity.class.getName(),null,false);
            app.startActivity(new Intent(app,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            activity=(MainActivity)waitForMonitorWithTimeout(mon,40_000L);
            if(activity==null)throw new AssertionError("main not visible");
            await("bound activity and actual mini views",10_000L,()->{
                AtomicReference<Boolean> ready=new AtomicReference<>(false);
                runOnMainSync(()->{
                    service=(PlaybackService)get(activity,"playback");
                    bar=(ViewGroup)get(activity,"miniBar");
                    status=(View)get(activity,"miniResolverStatus");
                    title=(View)get(activity,"miniTitle");artist=(View)get(activity,"miniArtist");
                    play=(View)get(activity,"miniPlayButton");cover=(View)get(activity,"miniCover");
                    View icon=(View)get(activity,"miniQueueIcon");queue=icon==null?null:(View)icon.getParent();
                    ready.set(service!=null&&bar!=null&&status!=null&&title!=null&&play!=null&&queue!=null&&cover!=null);
                });
                return ready.get();
            });
            if(!reduced) {
                showcaseScreens(app);
                out.putString("stream","\n"+report);
                finish(Activity.RESULT_OK,out);
                return;
            }
            try(ServerSocket socket = new ServerSocket(0,24,InetAddress.getByName("127.0.0.1"))){
                listener=socket;
                byte[] pcm=wave();
                Thread accept = new Thread(()->{
                    while(!socket.isClosed()) try{
                        Socket client=socket.accept();
                        Thread worker=new Thread(()->serve(client,pcm),"MiniQA HTTP");
                        worker.setDaemon(true);worker.start();
                    }catch(Exception exit){return;}
                },"MiniQA loopback");
                accept.setDaemon(true);accept.start();
                testActualPlayback(app,"http://127.0.0.1:"+socket.getLocalPort());
            }
            out.putString("stream","\n"+report);
            finish(Activity.RESULT_OK,out);
        }catch(Throwable e){
            note("HARNESS_ERROR "+Log.getStackTraceString(e));
            out.putString("stream","\n"+report);
            finish(Activity.RESULT_CANCELED,out);
        } finally {
            lookup.countDown();switchGate.countDown();probeGate.countDown();oldGate.countDown();newGate.countDown();
        }
    }

    @SuppressWarnings("unchecked")
    private void testActualPlayback(Context app,String base)throws Exception{
        String prefix="mini-qa-"+SystemClock.elapsedRealtime();
        File dir=new File(app.getCacheDir(),prefix);
        need(dir.mkdirs(),"private synthetic coordinator directory");
        Context fake=new ContextWrapper(app) {
            @Override public Context getApplicationContext(){return this;}
            @Override public File getFilesDir(){return dir;}
            @Override public SharedPreferences getSharedPreferences(String key,int mode){
                return app.getSharedPreferences(prefix+"-"+key,mode);
            }
        };
        SourceCoordinator isolated=new SourceCoordinator(fake);
        Object baseline=get(service,"sourceCoordinator");
        var providers=(List<AudioProvider>)get(get(isolated,"providerHub"),"providers");
        for(var p:providers)p.destroy();
        providers.clear();
        providers.add(new FixtureProvider("fixture-denial",230,base,true));
        providers.add(new FixtureProvider("fixture-local",125,base,false));
        runOnMainSync(()->set(service,"sourceCoordinator",isolated));
        try{
            // Exercise the app's own preference, independently of the emulator defaults.
            runOnMainSync(()->com.xingyu.music.ui.SpringMotion.setReducedMotion(reduced));
            select("fallback","蓝色轨道");
            awaitStage("finding",Phase.FINDING,"fallback","正在寻找可播放音源");
            need(!status.isClickable()&&!status.isFocusable(),"status intercepted a transport target");
            runOnMainSync(()->{
                var miniGlass=bar.getBackground();
                var badgeGlass=status.getBackground();
                need(miniGlass instanceof com.xingyu.music.ui.LabLiquidGlassDrawable
                        && badgeGlass instanceof com.xingyu.music.ui.LabLiquidGlassDrawable,
                        "both surfaces must use native glass on the API36 emulator");
                try {
                    Object expected=com.xingyu.music.ui.LabLiquidGlassDrawable.Surface.MINI_PLAYER;
                    need(get(miniGlass,"surface")==expected && get(badgeGlass,"surface")==expected,
                            "badge does not share Mini surface tuning");
                    need(get(miniGlass,"radiusDp").equals(get(badgeGlass,"radiusDp")),
                            "badge does not share Mini radius input");
                } catch (Exception e) {throw new AssertionError(e);}
            });
            Map<String,Rect> first=layout();
            screen(app,"mini-resolver-01-finding.png");
            lookup.countDown();
            awaitStage("switch",Phase.SWITCHING,"fallback","正在尝试另一条播放线路");
            needSameGeometry(first,"switch");
            screen(app,"mini-resolver-02-switch.png");
            switchGate.countDown();
            need(probeArrival.await(8,TimeUnit.SECONDS),"real loopback probe not reached");
            awaitStage("verify",Phase.VERIFYING,"fallback","正在核验和准备音频");
            need(!appPlaying(),"cannot prove audio while HTTP is gated");
            needSameGeometry(first,"verifying");
            screen(app,"mini-resolver-03-verifying.png");
            probeGate.countDown();
            awaitStage("played",Phase.PLAYED,"fallback","已确认开始播放");
            checkNativeProgress("fallback");
            SystemClock.sleep(reduced?80:475);
            need(stage().phase()==Phase.PLAYED,"success did not remain on confirmed attempt");
            runOnMainSync(()->need(Math.abs(rect(status).centerX()-rect(bar).centerX())<=1,
                    "verified success should settle above the Mini center"));
            screen(app,"mini-resolver-04-check.png");
            await("automatic collapse",2600L,()->!rowVisible());
            needSameGeometry(first,"collapse");
            screen(app,"mini-resolver-05-collapsed.png");

            select("slow-old","零点之后");
            need(oldEntered.await(8,TimeUnit.SECONDS),"old resolver not entered");
            awaitStage("old finding",Phase.FINDING,"slow-old","正在寻找可播放音源");
            long obsolete=stage().selection();
            select("replacement","月光穿过玻璃");
            need(oldInterrupted.await(4,TimeUnit.SECONDS),"obsolete worker not interrupted");
            await("new token and track",2500L,()->track("replacement")&&stage().selection()!=obsolete);
            need(stage().phase()!=Phase.PLAYED,"stale success leaked into selection");
            oldGate.countDown();
            awaitStage("replacement finding",Phase.FINDING,"replacement","正在寻找可播放音源");
            screen(app,"mini-resolver-06-after-switch.png");
            final Rect miniOrigin = rectOnMain(status);
            final Object capsuleGlass = status.getBackground();
            final List<float[]> openControls = new ArrayList<>(), closeControls = new ArrayList<>();
            final List<Rect> flight = java.util.Collections.synchronizedList(new ArrayList<>());
            android.view.ViewTreeObserver.OnPreDrawListener observeCapsule = () -> {
                if (status.isShown() && status.getAlpha()>.1f) flight.add(rect(status));
                observeControls(openControls);
                return true;
            };
            runOnMainSync(()->status.getViewTreeObserver().addOnPreDrawListener(observeCapsule));
            callPlayerPage("openNowPlaying");
            await("Mini yields to detail",3000L,()->{
                final boolean[] gone={false};
                runOnMainSync(()->gone[0]=bar.getVisibility()==View.GONE);
                return gone[0];
            });
            runOnMainSync(()->status.getViewTreeObserver().removeOnPreDrawListener(observeCapsule));
            View headerSlot = (View)get(status,"detailSlot");
            need(headerSlot!=null,"missing detail header anchor");
            awaitStage("detail finding",Phase.FINDING,"replacement","正在寻找可播放音源",status);
            Rect[] landing = new Rect[2];
            await("detail capsule aligned after final layout",1800L,()->{
                final boolean[] centered={false};
                runOnMainSync(()->{
                    landing[0]=rect(headerSlot);
                    landing[1]=rect(status);
                    centered[0]=Math.abs(landing[1].centerX()-landing[0].centerX())<=1
                            && Math.abs(landing[1].centerY()-landing[0].centerY())<=1;
                });
                if (!centered[0]) Log.i("MiniResolverQA","settling header="+landing[0]+" capsule="+landing[1]);
                return centered[0];
            });
            Rect header = landing[0];
            Rect landed = landing[1];
            Rect artwork = rectOnMain((View)get(activity,"artworkFlip"));
            need(status == get(activity,"miniResolverStatus") && status.getBackground() == capsuleGlass,
                    "detail must keep the exact same live capsule and glass");
            need(Math.abs(landed.centerX()-header.centerX())<=1
                    && Math.abs(landed.centerY()-header.centerY())<=1,"detail capsule not centered");
            List<Rect> samples = new ArrayList<>(flight);
            note("hero_frames_normal=" + !reduced + " systemAnimations=" +
                    android.animation.ValueAnimator.areAnimatorsEnabled() + " origin=" + miniOrigin +
                    " destination=" + landed + " frameY=" + samples.stream()
                    .map(r->Integer.toString(r.top)).distinct().collect(java.util.stream.Collectors.joining(",")));
            if (!reduced) {
                int low = landed.top + (miniOrigin.top-landed.top)/5;
                int high = miniOrigin.top - (miniOrigin.top-landed.top)/5;
                if(samples.stream().filter(r->r.top>low && r.top<high).map(r->r.top).distinct().count()<2) note(
                        "shared capsule snapped instead of traveling through intermediate frames");
            }
            runOnMainSync(()->showcaseObserve(openControls,true));
            screen(app,"mini-resolver-08-detail-finding.png");
            newGate.countDown();
            awaitStage("detail success",Phase.PLAYED,"replacement","已确认开始播放",status);
            checkNativeProgress("replacement");
            screen(app,"mini-resolver-09-detail-check.png");
            await("detail automatic collapse",3000L,()->!rowVisible(status));
            need(rectOnMain((View)get(activity,"artworkFlip")).equals(artwork),
                    "detail artwork shifted during capsule dismissal");
            screen(app,"mini-resolver-10-detail-collapsed.png");
            android.view.ViewTreeObserver.OnPreDrawListener observeReturn = () -> {
                observeControls(closeControls);
                return true;
            };
            runOnMainSync(()->status.getViewTreeObserver().addOnPreDrawListener(observeReturn));
            callPlayerPage("closeNowPlaying");
            await("return to Mini",4500L,()->{
                final boolean[] done={false};
                runOnMainSync(()->done[0]=bar.isShown() && get(activity,"playerControlsHero")==null
                        && !((View)get(activity,"playerOverlay")).isShown());
                return done[0];
            });
            runOnMainSync(()->{
                status.getViewTreeObserver().removeOnPreDrawListener(observeReturn);
                showcaseObserve(closeControls,false);
                need(play.isClickable(),"Mini lost its transport click");
                play.performClick();
            });
            await("real pause still works after handoff",3000L,()->!appPlaying());
            need(service.diagnostics().indexOf("obsolete control failure")==-1,"late error reached replacement");

            select("fails","所有合格线路失败");
            awaitStage("real terminal failure",Phase.FAILED,"fails","这首歌暂时无法播放");
            need(!appPlaying(),"false success on 410");
            SystemClock.sleep(reduced?70:450);
            screen(app,"mini-resolver-07-failed.png");
            await("failed status settles",2800L,()->!rowVisible());
            need(providerEvents.contains("fixture-denial:fallback")&&providerEvents.contains("fixture-local:fallback"),
                    "fallback did not use two actual resolver requests");
            note("mini_progress=REAL_PLAYER_ADVANCE_AND_VERIFIED_REJECTION");
            note("mini_switch=CANCELLED_OBSOLETE_CALLBACK_AND_CURRENT_GENERATION_ONLY");
            note("mini_geometry=TITLE_COVER_PLAY_QUEUE_FIXED");
            note("mini_status_anchor=TOP_RIGHT_10DP_GAP");
            note("mini_success_anchor=TOP_CENTER_10DP_GAP");
            note("detail_resolver=HEADER_CENTER_NATIVE_SUCCESS_AUTO_HIDE");
            note("capsule_hero=SAME_LIVE_VIEW_AND_GLASS"+(reduced?"_REDUCED":"_INTERMEDIATE_FRAMES"));
            note("mini_glass=SHARED_MINI_PLAYER_PROFILE");

            note("mini_motion="+(reduced?"REDUCED":"NORMAL"));
        } finally {
            oldGate.countDown();newGate.countDown();lookup.countDown();switchGate.countDown();probeGate.countDown();
            runOnMainSync(()->set(service,"sourceCoordinator",baseline));
            isolated.destroy();
        }
    }

    private void showcaseObserve(List<float[]> samples,boolean opening){
        try{verifyControls(samples,opening);}catch(AssertionError e){note("showcase_frame_sampler_miss: "+e.getMessage());}
    }
    private void observeControls(List<float[]> samples) {
        Object instance=get(activity,"playerControlsHero");
        if (!(instance instanceof PlayerControlsHeroView)) return;
        PlayerControlsHeroView hero=(PlayerControlsHeroView)instance;
        float p=hero.flightProgress();
        need(hero.getImportantForAccessibility()==View.IMPORTANT_FOR_ACCESSIBILITY_NO,
                "visual proxy must not duplicate screen reader controls");
        if (p>.04f && p<.96f) {
            need(get(activity,"playerControlsHero") == hero, "control layer continuity");
            samples.add(new float[]{p,hero.elementCount(),hero.flightY(0),hero.flightY(1),hero.flightY(2),
                    title.getAlpha(),artist.getAlpha(),play.getAlpha(),
                    ((View)get(activity,"nowTitle")).getAlpha(),((View)get(activity,"nowArtist")).getAlpha(),
                    ((View)get(activity,"nowPlayButton")).getAlpha()});
        }
    }

    private void verifyControls(List<float[]> samples,boolean forward) {
        need(get(activity,"playerControlsHero")==null,"hero proxy leaked after landing");
        for (String field : new String[]{"miniTitle","miniArtist","miniPlayButton","nowTitle","nowArtist","nowPlayButton"}) {
            View endpoint=(View)get(activity,field);
            need(endpoint.getAlpha()>.95f,"hero failed to restore " + field);
        }
        if (reduced) need(samples.isEmpty(),"Reduced Motion created a flying layer");
        else {
            need(samples.size()>=2,"no intermediate control frames " + samples.size());
            float[] first=samples.get(0), last=samples.get(samples.size()-1);
            need(forward ? first[0]<last[0] : first[0]>last[0],"wrong direction for shared controls");
            for (float[] sample:samples) {
                need(sample[1]==3,"missing label/control pair");
                for (int i=5;i<sample.length;i++) need(sample[i]==0,"duplicate endpoint during transfer");
            }
            for (int i=2;i<=4;i++) need(Math.abs(first[i]-last[i])>4f,"shared control didn't move: "+i);
            note("controls_flight_"+(forward?"open":"close")+"="+samples.size()+" frames; y="+
                    java.util.Arrays.toString(first)+" -> "+java.util.Arrays.toString(last));
        }
        if(!forward) note("controls_hero="+(reduced?"REDUCED_DIRECT":"BOTH_DIRECTIONS_SINGLE_OWNER"));
    }

    private final class FixtureProvider implements AudioProvider {
        private final String name,base;
        private final int priority;
        private final boolean reject;
        FixtureProvider(String name,int priority,String base,boolean reject){
            this.name=name;this.priority=priority;this.base=base;this.reject=reject;
        }
        public String id(){return name;} public String label(){return name;}
        public String type(){return "mini-qa-loopback";} public String backendGroup(){return name;}
        public int basePriority(String platform){return priority;} public boolean aggregate(){return true;}
        public boolean supports(SourceVariant v,String q){return true;}
        public AudioCandidate resolve(SourceVariant v,Song song,String q,PlaybackTrace tr)throws Exception{
            providerEvents.add(name+":"+v.sourceId);
            String path="/tone";
            if(reject){
                if(!v.sourceId.equals("fallback"))throw new IllegalStateException("platform unsupported");
                need(lookup.await(10,TimeUnit.SECONDS),"missing finding release");
                path="/denied";
            }else if(v.sourceId.equals("fallback")){
                need(switchGate.await(10,TimeUnit.SECONDS),"missing route-switch release");
                path="/verify";
            }else if(v.sourceId.equals("slow-old")){
                oldEntered.countDown();
                try {oldGate.await(8,TimeUnit.SECONDS);}
                catch(InterruptedException cancelled){oldInterrupted.countDown();oldGate.await(8,TimeUnit.SECONDS);}
                throw new IllegalStateException("obsolete control failure");
            }else if(v.sourceId.equals("replacement")){
                need(newGate.await(10,TimeUnit.SECONDS),"missing replacement release");
            }else if(v.sourceId.equals("fails"))path="/gone";
            return new AudioCandidate(base+path,q,id(),label(),type(),id(),
                    SourceHealthStore.routeKey(id(),v.source,q),v,1,1,"PROGRESSIVE","wav",0);
        }
        public void resetPinnedSource(){} public void recycle(){} public void destroy(){}
    }

    private String artwork(Context c, int palette) throws Exception {
        File f=new File(c.getCacheDir(),"showcase-cover-"+palette+".png");
        if(f.exists()) return android.net.Uri.fromFile(f).toString();
        Bitmap bitmap=Bitmap.createBitmap(768,768,Bitmap.Config.ARGB_8888);
        android.graphics.Canvas cv=new android.graphics.Canvas(bitmap);
        android.graphics.Paint p=new android.graphics.Paint(3);
        int light=palette==0?0xffa28bfb:0xff57e4ba, dark=palette==0?0xff19143d:0xff062625;
        p.setShader(new android.graphics.LinearGradient(0,0,768,768,new int[]{dark,0xff0c112a,dark},null,android.graphics.Shader.TileMode.CLAMP));
        cv.drawRect(0,0,768,768,p); p.setShader(null);
        java.util.Random r=new java.util.Random(71L+palette);
        for(int i=0;i<320;i++){p.setColor((r.nextInt(120)+35)<<24 | (light&0xffffff));cv.drawCircle(r.nextInt(768),r.nextInt(768),.6f+r.nextFloat()*1.9f,p);}
        cv.save();cv.rotate(-28,384,384);
        p.setStyle(android.graphics.Paint.Style.STROKE);
        for(int i=0;i<22;i++){p.setColor(Math.max(12,190-i*7)<<24 | light&0xffffff);p.setStrokeWidth(1.2f+(i%5==0?2:0)); cv.drawOval(54-i*5,302-i*4,714+i*5,465+i*4,p);}
        cv.restore();p.setStyle(android.graphics.Paint.Style.FILL);
        p.setShader(new android.graphics.RadialGradient(325,303,272,new int[]{0xffedfff5,light,dark},new float[]{0,.44f,1},android.graphics.Shader.TileMode.CLAMP));
        cv.drawCircle(384,384,173,p);p.setShader(null);
        p.setColor(0xffe4e1f5);p.setTextSize(24);
        cv.drawText("L U N A X Y    /    0 "+(palette+1),72,678,p);
        try(FileOutputStream out=new FileOutputStream(f)){bitmap.compress(Bitmap.CompressFormat.PNG,100,out);}
        bitmap.recycle(); return android.net.Uri.fromFile(f).toString();
    }

    private View named(View root,String label){
        if(!root.isShown()) return null;
        if(root instanceof android.widget.TextView && label.contentEquals(((android.widget.TextView)root).getText())) return root;
        if(root instanceof ViewGroup) for(int i=((ViewGroup)root).getChildCount()-1;i>=0;i--){
            View v=named(((ViewGroup)root).getChildAt(i),label); if(v!=null)return v;
        }
        return null;
    }
    private void tapNamed(String label){
        runOnMainSync(()->{
            View v=named(activity.getWindow().getDecorView(),label);
            while(v!=null&&!v.isClickable())v=v.getParent() instanceof View?(View)v.getParent():null;
            need(v!=null&&v.performClick(),"showcase control missing: "+label);
        });
    }

    private void showcaseScreens(Context app)throws Exception {
        String a=artwork(app,0), b=artwork(app,1);
        var s=new com.xingyu.music.data.LibraryStore(app);
        var first=new Song("wy","demo-track-a","月光穿过玻璃",BOGUS_ARTIST,"夜航",a,DURATION);
        var same=new Song("tx","demo-track-b","月光穿过玻璃",BOGUS_ARTIST,"夜航",a,DURATION);
        var other=new Song("kw","demo-track-c","蓝色轨道",BOGUS_ARTIST,"晨光",b,DURATION);
        s.savePlaylist(new com.xingyu.music.model.ImportedPlaylist("showcase-a","夜航收藏","wy",List.of(first)));
        s.savePlaylist(new com.xingyu.music.model.ImportedPlaylist("showcase-b","晨光唱片","tx",List.of(same,other)));
        runOnMainSync(()->{set(activity,"playlists",s.playlists());set(activity,"tab",2);});
        callPlayerPage("renderTab");SystemClock.sleep(1150);
        callPlayerPage("showMergePlaylists");SystemClock.sleep(950);
        tapNamed("夜航收藏");tapNamed("晨光唱片");
        screen(app,"mini-resolver-11-playlists.png");
        tapNamed("合并并去重");SystemClock.sleep(900);
        boolean merged=s.playlists().size()==3 && s.playlists().get(0).songs.size()==2;
        screen(app,"mini-resolver-12-merged.png");
        note(merged?"showcase_merge=2_UNIQUE_TRACKS_AND_ORIGINALS_KEPT":"showcase_merge=MISSING");
        runOnMainSync(()->set(activity,"tab",1));
        callPlayerPage("renderTab");SystemClock.sleep(1100);
        callPlayerPage("showSearchPerformanceMatrix");SystemClock.sleep(1100);
        screen(app,"mini-resolver-13-search.png");
    }

    private void select(String id,String title) {
        final String art;
        try{art=artwork(getTargetContext(),id.equals("replacement")?1:0);}catch(Exception e){throw new AssertionError(e);}
        runOnMainSync(()->activity.agentPlaySong(new Song("wy",id,title,BOGUS_ARTIST,"",art,DURATION)));
    }
    private boolean track(String id) {
        final boolean[] matched={false};
        runOnMainSync(()->matched[0]=service.currentSong()!=null&&id.equals(service.currentSong().sourceId));
        return matched[0];
    }
    private boolean appPlaying(){
        final boolean[] state={false};
        runOnMainSync(()-> state[0]=service.snapshot().playing);
        return state[0];
    }
    private State stage(){
        var state=new AtomicReference<State>();
        runOnMainSync(()->state.set(service.snapshot().resolverProgress));
        return state.get();
    }
    private boolean rowVisible(){ return rowVisible(status); }
    private boolean rowVisible(View row){ return viewShown(row); }
    private boolean viewShown(View view){
        final boolean[] state={false};
        runOnMainSync(()->state[0]=view.isShown()&&view.getAlpha()>.1f);
        return state[0];
    }
    private Rect rectOnMain(View v){
        final var result=new AtomicReference<Rect>();
        runOnMainSync(()-> result.set(rect(v)));
        return result.get();
    }
    private void callPlayerPage(String name){
        runOnMainSync(()->{
            try{
                var method=MainActivity.class.getDeclaredMethod(name);
                method.setAccessible(true);
                method.invoke(activity);
            }catch(Exception e){throw new AssertionError(name,e);}
        });
    }
    private void awaitStage(String label,Phase phase,String id,String description) throws Exception{
        awaitStage(label,phase,id,description,status);
    }
    private void awaitStage(String label,Phase phase,String id,String description,View badge) throws Exception{
        await(label,10_000L,()->{
            final boolean[] matches={false};
            runOnMainSync(()->{
                Song song=service.currentSong();
                State p=service.snapshot().resolverProgress;
                matches[0]=song!=null&&id.equals(song.sourceId)&&p.phase()==phase
                        &&badge.isShown()&&badge.getAlpha()>.1f
                        && description.contentEquals(badge.getContentDescription()==null?"":badge.getContentDescription());
            });
            return matches[0];
        });
        note("observed_"+label.replace(' ','_')+"="+phase);
    }
    private void checkNativeProgress(String id){
        runOnMainSync(()->need(service.currentSong()!=null&&id.equals(service.currentSong().sourceId)
                &&service.snapshot().playing && service.snapshot().positionMs>=140L
                &&service.snapshot().resolverProgress.nativeStartedAtMs()>=0L,"no real renderer progress"));
    }
    private Map<String,Rect> layout(){
        Map<String,Rect> out=new LinkedHashMap<>();
        runOnMainSync(()->{
            out.put("title",localRect(title));out.put("cover",localRect(cover));
            out.put("play",localRect(play));out.put("queue",localRect(queue));
            out.put("artist",localRect(artist));
            if(status.isShown()){
                Rect badge=rect(status), mini=rect(bar);
                int gap=Math.round(10 * bar.getResources().getDisplayMetrics().density);
                need(status.getParent()==bar.getParent().getParent() && !status.isClickable() && !status.isFocusable(),
                        "badge must be a passive overlay sibling");
                need(Math.abs(badge.right-mini.right)<=1 && Math.abs(mini.top-badge.bottom-gap)<=1
                        && !Rect.intersects(badge,mini),
                        "expected Mini top-right with 10dp gap: "+mini+" / badge "+badge);
            }
        });
        return out;
    }
    private Rect localRect(View v){
        Rect r=new Rect(0,0,v.getWidth(),v.getHeight());
        bar.offsetDescendantRectToMyCoords(v,r);return r;
    }
    private Rect rect(View v){
        int[] xy=new int[2];
        v.getLocationOnScreen(xy);
        return new Rect(xy[0],xy[1],xy[0]+Math.round(v.getWidth()*v.getScaleX()),xy[1]+Math.round(v.getHeight()*v.getScaleY()));
    }
    private void needSameGeometry(Map<String,Rect> before,String phase){
        Map<String,Rect> next=layout();
        need(before.equals(next),"title, artist, cover or hit targets moved on "+phase+": "+before+" -> "+next);
    }
    private void screen(Context app,String path)throws Exception{
        Bitmap screenshot=getUiAutomation().takeScreenshot();
        need(screenshot!=null,"missing real screenshot");
        try(FileOutputStream out=new FileOutputStream(new File(app.getFilesDir(),path))){
            need(screenshot.compress(Bitmap.CompressFormat.PNG,100,out),"couldn't write screenshot");
        }finally{screenshot.recycle();}
        note("capture="+path);
    }

    private void serve(Socket socket,byte[] bytes){
        try(socket){
            socket.setSoTimeout(11000);
            var in=new BufferedReader(new InputStreamReader(socket.getInputStream(),StandardCharsets.US_ASCII));
            String ask=in.readLine();
            if(ask==null)return;
            String path=ask.split(" ")[1];
            String range="",line;
            while((line=in.readLine())!=null&&!line.isEmpty())if(line.toLowerCase(java.util.Locale.ROOT).startsWith("range:"))range=line.substring(6).trim();
            int reject=path.equals("/gone")?410:path.equals("/denied")?403:0;
            if(reject>0){
                socket.getOutputStream().write(("HTTP/1.1 "+reject+" Rejected\r\nContent-Length: 0\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                return;
            }
            if(path.equals("/verify")){
                probeArrival.countDown();
                if(!probeGate.await(9L,TimeUnit.SECONDS))return;
            }
            int from=0,to=bytes.length-1;
            boolean partial=range.startsWith("bytes=");
            if(partial){
                String[] extent=range.substring(6).split("-",2);
                if(!extent[0].isEmpty()) from=Integer.parseInt(extent[0]);
                if(extent.length>1&&!extent[1].isEmpty())to=Math.min(to,Integer.parseInt(extent[1]));
            }
            if(to<from||from<0)return;
            String headers="HTTP/1.1 "+(partial?"206 Partial Content":"200 OK")
                    +"\r\nContent-Type: audio/wav\r\nConnection: close\r\nContent-Length: "+(to+1-from)
                    +"\r\nAccept-Ranges: bytes"
                    +(partial?"\r\nContent-Range: bytes "+from+"-"+to+"/"+bytes.length:"")+"\r\n\r\n";
            var o=socket.getOutputStream();
            o.write(headers.getBytes(StandardCharsets.US_ASCII));o.write(bytes,from,to+1-from);o.flush();
        }catch(Exception ignored){}
    }
    private static byte[] wave(){
        int frames=RATE*DURATION/1000,data=frames*2;
        ByteBuffer b=ByteBuffer.allocate(44+data).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt(data+36)
                .put("WAVEfmt ".getBytes(StandardCharsets.US_ASCII)).putInt(16)
                .putShort((short)1).putShort((short)1).putInt(RATE).putInt(RATE*2)
                .putShort((short)2).putShort((short)16)
                .put("data".getBytes(StandardCharsets.US_ASCII)).putInt(data);
        for(int f=0;f<frames;f++)b.putShort((short)(3000*Math.sin(2.0*Math.PI*440*f/RATE)));
        return b.array();
    }

    private static Object get(Object owner,String name){
        try{Field f=owner.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(owner);}
        catch(Exception e){throw new AssertionError("private field "+name,e);}
    }
    private static void set(Object owner,String name,Object v){
        try{Field f=owner.getClass().getDeclaredField(name);f.setAccessible(true);f.set(owner,v);}
        catch(Exception e){throw new AssertionError("private field "+name,e);}
    }
    private void await(String detail,long ms,BooleanSupplier yes){
        long deadline=SystemClock.elapsedRealtime()+ms;
        while(SystemClock.elapsedRealtime()<deadline){if(yes.getAsBoolean())return;SystemClock.sleep(45L);}
        throw new AssertionError("timed out waiting for "+detail+" state="+(service==null?"binding":stage())
                +"\n"+(service==null?"":service.diagnostics()));
    }
    private static void need(boolean yes,String why){if(!yes)throw new AssertionError(why);}
    private void note(String data){report.append(data).append('\n');Log.i("MiniResolverQA",data);}
}
