package com.xingyu.music.qa;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.SystemClock;
import android.animation.ValueAnimator;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import com.xingyu.music.MainActivity;
import com.xingyu.music.model.ImportedPlaylist;
import com.xingyu.music.model.Song;
import com.xingyu.music.data.PlaybackSessionStore;
import com.xingyu.music.ui.AppearanceSystem;
import org.json.JSONArray;
import java.io.*;
import java.lang.reflect.*;
import java.util.*;

/** Actual Android view/lifecycle assertions, in an isolated disposable package only. */
public final class AnimationInstrumentation extends Instrumentation {
    interface Action { void run() throws Exception; }
    interface Condition { boolean get() throws Exception; }
    private MainActivity activity;
    private final List<ImportedPlaylist> fixtures = new ArrayList<>();
    private final StringBuilder report = new StringBuilder();
    private int checks;
    private boolean reduced;
    private boolean slowInit;
    private final java.util.concurrent.CountDownLatch startupWorkGate = new java.util.concurrent.CountDownLatch(1);
    private int activityCreates;
    private int startupFrames;
    private Throwable startupProbeError;
    private Object startupObservedHome;
    private final StringBuilder startupTrace = new StringBuilder("uptimeMs,logoAlpha,starSpeed,homeIdentity\n");
    @Override public void onCreate(Bundle args) { super.onCreate(args); reduced = "true".equals(args.getString("reduced")); slowInit = "true".equals(args.getString("slowinit")); start(); }
    @Override public void callActivityOnCreate(Activity created, Bundle state) {
        if (created instanceof MainActivity) {
            activityCreates++;
            if (slowInit && activityCreates == 1) {
                try {
                    java.util.concurrent.ExecutorService executor=(java.util.concurrent.ExecutorService)get(created,"io");
                    for(int i=0;i<6;i++) executor.submit(() -> {try {startupWorkGate.await();}catch(InterruptedException e){Thread.currentThread().interrupt();}});
                } catch(Exception e) {throw new RuntimeException(e);}
            }
        }
        super.callActivityOnCreate(created, state);
        if (!(created instanceof MainActivity)) return;
        final boolean first = activity == null;
        activity = (MainActivity) created;
        if (!first || reduced) return;
        // startActivitySync waits for main-loop idle and can return AFTER most of the animation.
        // Observe frames from onCreate instead, without changing the production timeline.
        try {
            final MainActivity target=activity;
            final View root=(View)get(target,"appRoot");
            final Object stars=get(target,"stars");
            final Object[] home={null};
            final float[] previous={1f};
            root.postOnAnimation(new Runnable() {
                @Override public void run() {
                    try {
                        check(stars==get(target,"stars"),"starfield instance continuous");
                        if((boolean)get(target,"startupRevealRunning")) {
                            ViewGroup host=(ViewGroup)get(target,"pageHost");
                            if(home[0]==null) {home[0]=host.getChildAt(0); startupObservedHome=home[0];}
                            check(home[0]==host.getChildAt(0),"home never replaced during reveal");
                            View logo=(View)get(target,"startupLogo");
                            float alpha=logo==null?0f:logo.getAlpha();
                            check(alpha<=previous[0]+.001f,"logo only fades out");
                            previous[0]=alpha;
                            startupFrames++;
                            startupTrace.append(SystemClock.uptimeMillis()).append(',').append(alpha).append(',')
                                    .append(((com.xingyu.music.ui.StarfieldView)stars).motionSpeedMultiplier()).append(',')
                                    .append(System.identityHashCode(home[0])).append('\n');
                        }
                        if(!(boolean)get(target,"startupComplete")) root.postOnAnimation(this);
                    } catch(Throwable e) { startupProbeError=e; }
                }
            });
        } catch(Throwable e) { startupProbeError=e; }
    }
    @Override public void onStart() {
        Bundle result = new Bundle();
        try {
            check(getTargetContext().getPackageName().equals("com.xingyu.music.animationqa"), "isolated identity");
            seed();
            Intent launch = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                    .setClassName(getTargetContext(), "com.xingyu.music.LauncherStarNote").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            long started = SystemClock.uptimeMillis();
            // The starfield continuously posts frames. Do not wait for the Looper to become
            // idle (startActivitySync can wait indefinitely); observe lifecycle explicitly.
            getTargetContext().startActivity(launch);
            await(() -> activity != null, "launcher Activity created");
            if (!reduced) testStartupFrames();
            await(() -> (boolean)get(activity, "startupComplete"), "startup completes");
            if (slowInit) {
                ui(() -> {
                    check(!(boolean)get(activity,"libraryBootstrapReady"),"real home is shown with all initialization workers blocked");
                    ViewGroup host=(ViewGroup)get(activity,"pageHost");
                    check(host.getChildCount()==1 && host.getChildAt(0).isShown(),"home is visible independently of disk initialization");
                    check(findText(host,"每日推荐")!=null,"actual home cards, not a loading shell, appear before stores");
                });
                startupWorkGate.countDown();
                report.append("Blocked initialization: real home visible before library work, PASS\n");
            }
            report.append("Launch to complete: ").append(SystemClock.uptimeMillis() - started).append(" ms\n");
            ui(() -> {
                check(get(activity, "startupLogo") == null, "logo removed after reveal");
                ViewGroup host = (ViewGroup)get(activity, "pageHost");
                check(host.getChildCount() == 1, "one home page");
                check(!host.getChildAt(0).getClass().getSimpleName().equals("CurtainRevealFrame"), "large library starts with actual home");
                check(((View)get(activity,"safeLayer")).getAlpha() == 1f, "home settled");
            });
            screenshot("home-final");
            final Object[] settledHome={null};
            ui(() -> settledHome[0]=reduced?((ViewGroup)get(activity,"pageHost")).getChildAt(0):startupObservedHome);
            await(() -> get(activity,"playback")!=null,"playback reconnects after reveal");
            await(() -> (boolean)get(activity,"libraryBootstrapReady"),"library hydrates in place");
            await(() -> {
                android.widget.ImageView art=firstImage((View)get(activity,"homeRecentSection"));
                return art!=null && art.getDrawable()!=null && art.getAlpha()==1f;
            },"recent artwork actually loads and finishes its fade");
            SystemClock.sleep(180);
            ui(() -> check(settledHome[0]==((ViewGroup)get(activity,"pageHost")).getChildAt(0),"restored playback does not refresh home"));
            ui(() -> report.append("Voice callback checks: ").append(VoiceSessionDeviceChecks.run(getTargetContext())).append('\n'));
            testMediaReturn();
            ui(() -> {
                View home=((ViewGroup)get(activity,"pageHost")).getChildAt(0);
                // A newly observed track used to rebuild the complete home page.
                activity.onPlaybackChanged(new com.xingyu.music.model.PlaybackSnapshot(
                        fixtures.get(0).songs.get(2),false,0,180000,2,4,null));
                check(home==((ViewGroup)get(activity,"pageHost")).getChildAt(0),"new-track snapshot only updates recent section");
            });
            if (reduced) {
                showLibrary(); tapPlaylist(0);
                await(() -> get(activity, "openPlaylist") != null, "reduced motion opens detail");
                ui(() -> check(get(activity,"activePlaylistHeroMorph") == null, "reduced motion skips proxy"));
                ui(() -> invoke(activity,"closePlaylistToLibrary"));
                SystemClock.sleep(400);
                assertLibraryRestored();
            } else {
                showLibrary();
                testPush(0, "small");
                testPop();
                testPush(1, "large-799");
                testPop();
                testInterruptedPush();
                testResume();
                testGeometryFallback();
            }
            report.append("PASS: ").append(checks).append(" Android assertions\n");
            result.putString("stream", report.toString());
            writeReport();
            finish(Activity.RESULT_OK, result);
        } catch (Throwable error) {
            startupWorkGate.countDown();
            StringWriter sw = new StringWriter(); error.printStackTrace(new PrintWriter(sw));
            report.append("FAIL\n").append(sw);
            try { screenshot("failure"); writeReport(); } catch (Exception ignored) { }
            result.putString("stream", report.toString()); finish(Activity.RESULT_CANCELED, result);
        }
    }
    private void testMediaReturn() throws Exception {
        MainActivity original=activity;
        final Object[] page={null}, recent={null};
        ui(() -> {
            page[0]=((ViewGroup)get(activity,"pageHost")).getChildAt(0);
            recent[0]=((ViewGroup)get(activity,"homeRecentSection")).getChildAt(1);
            activity.moveTaskToBack(true);
        });
        SystemClock.sleep(150);
        // Match PlaybackService's notification: explicit MainActivity, no SINGLE_TOP/CLEAR_TOP.
        android.app.PendingIntent entry=android.app.PendingIntent.getActivity(getTargetContext(),901,
                new Intent(getTargetContext(),MainActivity.class),
                android.app.PendingIntent.FLAG_UPDATE_CURRENT|android.app.PendingIntent.FLAG_IMMUTABLE);
        entry.send();
        SystemClock.sleep(350);
        ui(() -> {
            check(activity==original && activityCreates==1,"launcher alias to media notification reuses the same Activity");
            check(page[0]==((ViewGroup)get(activity,"pageHost")).getChildAt(0),"media return retains exact home view");
            check(recent[0]==((ViewGroup)get(activity,"homeRecentSection")).getChildAt(1),"media return retains loaded recent cards");
            check(get(activity,"startupLogo")==null && !(boolean)get(activity,"startupRevealRunning"),"media return never replays launch scene");
        });
        entry.cancel();
        report.append("Media return: same Activity/home/recent views, PASS\n");
    }
    private void testStartupFrames() throws Exception {
        await(() -> (boolean)get(activity,"startupComplete"), "observe full startup timeline");
        ui(() -> {
            if(startupProbeError!=null) throw new Exception(startupProbeError);
            check(startupFrames>3,"sampled multiple startup frames from onCreate");
            report.append("Observed startup frames: ").append(startupFrames).append('\n');
        });
        try(FileOutputStream f=new FileOutputStream(new File(out(),"startup-frames.csv"))) {
            f.write(startupTrace.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
    }
    private void showLibrary() throws Exception {
        ui(() -> { set(activity,"tab",2); set(activity,"suppressNextPageAnimation",true); invoke(activity,"renderTab"); });
        SystemClock.sleep(1100); // normal library navigation may progressively materialize large lists
    }
    private void tapPlaylist(int index) throws Exception {
        ui(() -> {
            ViewGroup host=(ViewGroup)get(activity,"pageHost");
            TextView label=findText(host,fixtures.get(index).name);
            check(label!=null,"playlist label laid out");
            View row=label;
            while(row!=null && !row.hasOnClickListeners()) row=row.getParent() instanceof View ? (View)row.getParent() : null;
            check(row!=null,"real clickable playlist card");
            row.performClick();
            if(!reduced) {
                List<?> hidden=(List<?>)get(activity,"playlistSourceHiddenViews");
                check(!hidden.isEmpty(),"source siblings hidden immediately on tap");
                for(Object v:hidden) check(((View)v).getVisibility()==View.INVISIBLE,"source sibling cannot draw during layout");
                check(((View)get(activity,"playlistHeroSourceRow")).isShown(),"source card stays visible until proxy handoff");
            }
        });
    }
    private void testPush(int index, String name) throws Exception {
        tapPlaylist(index);
        await(() -> get(activity,"activePlaylistHeroMorph")!=null,"shared proxy created");
        final int[] samples={0};
        long end=SystemClock.uptimeMillis()+2000;
        while(SystemClock.uptimeMillis()<end) {
            final boolean[] done={false};
            ui(() -> {
                done[0]=get(activity,"activePlaylistHeroMorph")==null;
                if(done[0]) return;
                View root=(View)get(activity,"activePlaylistTransitionOutgoing");
                if(root==null) return; // proxy survives one final frame after ownership handoff
                check(root.getVisibility()==View.INVISIBLE && root.getAlpha()==0f,"no source-page ghost during push");
                check(((View)get(activity,"activePlaylistHeroCard")).getAlpha()==0f,"one owner of shared card");
                samples[0]++;
            });
            if(done[0]) break;
            if(samples[0]==3) screenshot(name+"-flight");
            SystemClock.sleep(20);
        }
        check(samples[0]>2,"sampled push frames");
        await(() -> get(activity,"activePlaylistTransitionIncoming")==null,"push settles");
        ui(() -> {
            check(((ViewGroup)get(activity,"pageHost")).getChildCount()==1,"old page removed");
            check(((View)get(activity,"activePlaylistHeroCard")).getAlpha()==1f,"detail card owns final frame");
            check(((List<?>)get(activity,"playlistSourceHiddenViews")).isEmpty(),"source visibility mask released");
        });
        SystemClock.sleep(350); screenshot(name+"-detail");
    }
    private void testPop() throws Exception {
        ui(() -> invoke(activity,"closePlaylistToLibrary"));
        await(() -> get(activity,"activePlaylistTransitionIncoming")==null && get(activity,"openPlaylist")==null,"pop settles");
        SystemClock.sleep(100); assertLibraryRestored();
    }
    private void testInterruptedPush() throws Exception {
        tapPlaylist(0);
        await(() -> get(activity,"activePlaylistHeroMorph")!=null,"interruptible hero starts");
        SystemClock.sleep(80);
        ui(() -> invoke(activity,"closePlaylistToLibrary"));
        await(() -> get(activity,"activePlaylistTransitionIncoming")==null,"reversed push settles");
        assertLibraryRestored();
    }
    private void testResume() throws Exception {
        final Object[] star={null};
        ui(() -> {star[0]=get(activity,"stars"); activity.moveTaskToBack(true);});
        SystemClock.sleep(250);
        getTargetContext().startActivity(new Intent().setClassName(getTargetContext(),"com.xingyu.music.MainActivity")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_CLEAR_TOP));
        SystemClock.sleep(400);
        ui(() -> {check(star[0]==get(activity,"stars"),"warm resume keeps scene"); check(get(activity,"startupLogo")==null,"warm resume does not replay logo");});
    }
    private void testGeometryFallback() throws Exception {
        showLibrary(); // A plain media return now intentionally opens Home.
        // Destroy destination geometry before the posted measurement; production must recover.
        tapPlaylist(0);
        ui(() -> set(activity,"activePlaylistHeroCard",null));
        SystemClock.sleep(1200);
        ui(() -> {
            check(((List<?>)get(activity,"playlistSourceHiddenViews")).isEmpty(),"fallback releases source mask");
            ViewGroup host=(ViewGroup)get(activity,"pageHost");
            check(host.getChildCount()==1 && host.getChildAt(0).getVisibility()==View.VISIBLE,"fallback leaves usable page");
        });
    }
    private void assertLibraryRestored() throws Exception {
        ui(() -> {
            ViewGroup host=(ViewGroup)get(activity,"pageHost");
            check(host.getChildCount()==1,"one library after return");
            View page=host.getChildAt(0);
            check(page.getVisibility()==View.VISIBLE && page.getAlpha()==1f,"library fully restored");
            TextView title=findText(page,fixtures.get(0).name);
            check(title!=null && title.isShown(),"source card restored");
            check(((List<?>)get(activity,"playlistSourceHiddenViews")).isEmpty(),"no hidden siblings retained");
        });
    }
    private android.widget.ImageView firstImage(View view) {
        if(view instanceof android.widget.ImageView) return (android.widget.ImageView)view;
        if(view instanceof ViewGroup) for(int i=0;i<((ViewGroup)view).getChildCount();i++) {
            android.widget.ImageView found=firstImage(((ViewGroup)view).getChildAt(i));
            if(found!=null)return found;
        }
        return null;
    }
    private void seed() throws Exception {
        Context c=getTargetContext();
        c.getSharedPreferences("lunaxy_onboarding",0).edit().putBoolean("first_run_guide_v1_done",true).commit();
        c.getSharedPreferences(AppearanceSystem.PREFS,0).edit().putBoolean(AppearanceSystem.KEY_REDUCE_MOTION,reduced).commit();
        android.content.SharedPreferences.Editor coach=c.getSharedPreferences("lunaxy_context_coach_v1",0).edit();
        for(Field f:MainActivity.class.getDeclaredFields()) if(f.getName().startsWith("COACH_") && f.getType()==String.class) {f.setAccessible(true);coach.putBoolean((String)f.get(null),true);}
        coach.commit();
        List<String> coverUris=new ArrayList<>();
        for(int i=0;i<4;i++) {
            File image=new File(c.getFilesDir(),"qa-cover-"+i+".png");
            Bitmap cover=Bitmap.createBitmap(384,384,Bitmap.Config.ARGB_8888);
            cover.eraseColor(new int[]{0xff724ca8,0xff429aaa,0xffdd8555,0xff559868}[i]);
            try(FileOutputStream output=new FileOutputStream(image)){cover.compress(Bitmap.CompressFormat.PNG,100,output);}
            cover.recycle();
            coverUris.add(android.net.Uri.fromFile(image).toString());
        }
        List<Song> songs=new ArrayList<>();
        for(int i=0;i<799;i++) songs.add(new Song("wy","qa-"+i,"星际漫游 "+(i+1),"Lunaxy QA","Animation QA",coverUris.get(i%4),180000));
        JSONArray lists=new JSONArray();
        for(int i=0;i<32;i++) {
            ImportedPlaylist p=new ImportedPlaylist("qa-list-"+i,i==0?"夜航 · 16 首":i==1?"星河 · 799 首":"收藏歌单 "+i,"local",new ArrayList<>(songs.subList(0,i==1?799:16)),i);
            fixtures.add(p);lists.put(p.toJson());
        }
        JSONArray history=new JSONArray();for(int i=0;i<4;i++)history.put(songs.get(i).toJson());
        c.getSharedPreferences("xingyu_library_v3",0).edit().putString("playlists",lists.toString()).putString("history",history.toString()).commit();
        new PlaybackSessionStore(c).save(new ArrayList<>(songs.subList(0,4)),0,18000,180000,true);
    }
    private TextView findText(View v,String s) {if(v instanceof TextView && ((TextView)v).getText().toString().equals(s))return (TextView)v;if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){TextView t=findText(((ViewGroup)v).getChildAt(i),s);if(t!=null)return t;}return null;}
    private Object get(Object o,String name)throws Exception{Field f=o.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(o);}
    private void set(Object o,String name,Object value)throws Exception{Field f=o.getClass().getDeclaredField(name);f.setAccessible(true);f.set(o,value);}
    private Object invoke(Object o,String name)throws Exception{Method m=o.getClass().getDeclaredMethod(name);m.setAccessible(true);return m.invoke(o);}
    private void check(boolean ok,String name){if(!ok)throw new AssertionError(name);checks++;}
    private void ui(Action action)throws Exception{final Throwable[] error={null};runOnMainSync(()->{try{action.run();}catch(Throwable e){error[0]=e;}});if(error[0]!=null)throw new Exception(error[0]);}
    private void await(Condition condition,String name)throws Exception{long end=SystemClock.uptimeMillis()+7000;while(SystemClock.uptimeMillis()<end){final boolean[] ok={false};ui(()->ok[0]=condition.get());if(ok[0]){check(true,name);return;}SystemClock.sleep(15);}throw new AssertionError("timeout: "+name);}
    private File out(){File f=new File(getTargetContext().getExternalFilesDir(null),"animation-qa");f.mkdirs();return f;}
    private void screenshot(String name)throws Exception{Bitmap b=getUiAutomation().takeScreenshot();try(FileOutputStream f=new FileOutputStream(new File(out(),name+".png"))){b.compress(Bitmap.CompressFormat.PNG,100,f);}b.recycle();}
    private void writeReport()throws Exception{try(FileOutputStream f=new FileOutputStream(new File(out(),reduced?"reduced-report.txt":"report.txt"))){f.write(report.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));}}
}
