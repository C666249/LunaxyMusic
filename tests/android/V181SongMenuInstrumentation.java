package com.xingyu.music.qa;

import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.xingyu.music.MainActivity;
import com.xingyu.music.data.LibraryStore;
import com.xingyu.music.model.ImportedPlaylist;
import com.xingyu.music.model.Song;
import com.xingyu.music.playback.PlaybackService;
import com.xingyu.music.ui.IconView;
import com.xingyu.music.ui.LabLiquidGlassDrawable;
import com.xingyu.music.ui.NowPlayingActionsSheet;
import com.xingyu.music.ui.SpringMotion;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;

public final class V181SongMenuInstrumentation extends Instrumentation {
    private MainActivity activity;
    private boolean isolated, reduced;
    private final Song current = new Song("local", "v181-current", "当前测试曲目", "合成测试资料", "", "", 60000L);
    private final Song song = new Song("local", "v181-other", "长歌名测试：清晨窗边与远方的蓝色天空和晚霞", "合成测试资料", "", "", 60000L);
    private final Song tail = new Song("local", "v181-tail", "队列尾部测试", "合成测试资料", "", "", 60000L);
    private final String sourceId = "local:v181-source";
    private final String destId = "local:v181-destination";
    private final String currentId = "local:v181-current-menu";

    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        isolated = args != null && "1".equals(args.getString("isolated_emulator"));
        reduced = args != null && "1".equals(args.getString("reduced_motion"));
        start();
    }
    @Override public void onStart() {
        Bundle output = new Bundle();
        try {
            need(isolated && (Build.HARDWARE.contains("ranchu") || Build.HARDWARE.contains("goldfish")), "Disposable emulator required");
            Context context = getTargetContext();
            context.getSharedPreferences("lunaxy_onboarding", Context.MODE_PRIVATE).edit().putBoolean("first_run_guide_v1_done", true).commit();
            android.content.SharedPreferences.Editor coach = context.getSharedPreferences("lunaxy_context_coach_v1", 0).edit();
            for (Field f : MainActivity.class.getDeclaredFields()) if (f.getName().startsWith("COACH_") && f.getType()==String.class) {
                f.setAccessible(true); coach.putBoolean((String)f.get(null),true);
            }
            coach.commit();
            ActivityMonitor monitor = addMonitor(MainActivity.class.getName(), null, false);
            context.startActivity(new Intent(context, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            activity = (MainActivity) waitForMonitorWithTimeout(monitor, 60000);
            need(activity != null, "MainActivity launch");
            await(() -> Boolean.TRUE.equals(read(activity,"startupComplete")) && Boolean.TRUE.equals(read(activity,"libraryBootstrapReady")), "library startup");
            ui(() -> {
                SpringMotion.setReducedMotion(reduced);
                method("ensurePlaybackServiceStarted").invoke(activity);
                return null;
            });
            await(() -> read(activity,"playback") != null, "playback service bound");
            ui(() -> {
                // Seed metadata only: no playQueue or remote source resolution.
                PlaybackService service = (PlaybackService)read(activity,"playback");
                @SuppressWarnings("unchecked") List<Song> queue = (List<Song>)read(service,"queue");
                queue.clear(); queue.add(current); queue.add(tail);
                field(service,"index").setInt(service,0);
                LibraryStore store = store();
                store.savePlaylist(new ImportedPlaylist(sourceId,"测试源歌单","local",List.of(song,current)));
                store.savePlaylist(new ImportedPlaylist(currentId,"当前歌曲测试歌单","local",List.of(current)));
                List<ImportedPlaylist> all = store.savePlaylist(new ImportedPlaylist(destId,"测试目标歌单","local",List.of()));
                field(activity,"playlists").set(activity,all);
                field(activity,"tab").setInt(activity,2);
                field(activity,"openPlaylist").set(activity, findPlaylist(sourceId));
                field(activity,"suppressNextPageAnimation").setBoolean(activity,true);
                method("renderTab").invoke(activity);
                return null;
            });
            await(() -> visibleRowMore(song.title) != null, "real playlist row is visible");
            open(song);
            verifySheet(false, true);
            screenshot("v181-list-menu.png");
            tap("收藏");
            await(() -> store().isFavorite(song) && action("取消收藏") != null && sheet()!=null,"favorite persisted in place");
            tap("取消收藏");
            await(() -> !store().isFavorite(song) && action("收藏") != null && sheet()!=null,"unfavorite persisted in place");
            tap("下一首播放");
            await(() -> !overlay().isShown() && keys().equals(List.of(current.key(),song.key(),tail.key())), "next inserts fixture after current");
            open(song);
            tap("加入播放列表");
            await(() -> !overlay().isShown() && keys().equals(List.of(current.key(),tail.key(),song.key())), "queue end reorders fixture");
            open(song);
            tap("添加到歌单");
            await(() -> text(overlay(),"测试目标歌单") != null, "existing add playlist chooser");
            tapView(ui(() -> text(overlay(),"测试目标歌单")));
            await(() -> has(destId,song), "destination persisted");
            open(song);
            tap("歌曲信息");
            await(() -> text(overlay(),"知道了")!=null,"song info dialog");
            tapView(ui(() -> text(overlay(),"知道了")));
            await(() -> !overlay().isShown(),"info returned");
            if (reduced) displayPlaylist(currentId);
            open(current);
            verifySheet(true,true);
            screenshot("v181-current-menu.png");
            // The current-only controls appear but no player-only toggle or budget.
            back();
            await(() -> !overlay().isShown(), "system Back closes only menu");
            if (reduced) displayPlaylist(sourceId);
            open(song);
            // The destructive action retains its original scoped removal semantics.
            tap("从该歌单删除");
            await(() -> !has(sourceId,song) && has(destId,song) && keys().contains(song.key()),"scoped playlist removal");
            // Generic non-playlist entry uses the same UI but never offers playlist deletion.
            ui(() -> {method("showSongActions",Song.class).invoke(activity,song); return null;});
            await(() -> settled(), "ordinary menu settled");
            verifySheet(false,false);
            screenshot("v181-generic-menu.png");
            back();
            await(() -> !overlay().isShown(),"generic close");
            output.putString("song_menu","REAL_ANDROID_PLAYLIST_ROW_QUICK_ACTIONS_GLASS_SCOPE_PERSISTENCE_AND_BACK");
            output.putString("mode",reduced?"reduced":"normal");
            finish(-1,output);
        } catch(Throwable failure) {
            output.putString("error", android.util.Log.getStackTraceString(failure));
            try { screenshot("v181-failure.png"); } catch(Throwable ignored){}
            finish(1,output);
        }
    }

    private void displayPlaylist(String id) throws Exception {
        ui(() -> {
            field(activity,"openPlaylist").set(activity,findPlaylist(id));
            field(activity,"suppressNextPageAnimation").setBoolean(activity,true);
            method("renderTab").invoke(activity);
            return null;
        });
        SystemClock.sleep(500);
    }
    private LibraryStore store() throws Exception {return (LibraryStore)read(activity,"store");}
    private ImportedPlaylist findPlaylist(String id) throws Exception {
        for(ImportedPlaylist p:store().playlists()) if(id.equals(p.id)) return p;
        throw new AssertionError("Missing playlist "+id);
    }
    private boolean has(String id, Song s) throws Exception {
        return findPlaylist(id).songs.stream().anyMatch(track->track.key().equals(s.key()));
    }
    private List<String> keys() throws Exception {
        return ((PlaybackService)read(activity,"playback")).queueSnapshot().stream().map(Song::key).collect(java.util.stream.Collectors.toList());
    }
    private ViewGroup overlay() throws Exception {return (ViewGroup)read(activity,"modalOverlay");}
    private NowPlayingActionsSheet sheet() throws Exception {return (NowPlayingActionsSheet)byType(overlay(),NowPlayingActionsSheet.class);}
    private boolean settled() throws Exception {
        return overlay().isShown() && sheet()!=null && sheet().getHeight()>0 &&
            overlay().getChildCount()==1 && Math.abs(overlay().getChildAt(0).getTranslationY())<0.5f && overlay().getAlpha()>.99f;
    }
    private View visibleRowMore(String title) throws Exception {
        View root=(View)read(activity,"activePlaylistDetailSongHost");
        TextView label = root == null ? null : text(root,title);
        if(label==null) return null;
        View row=(View)label.getParent().getParent();
        View more=icon(row,IconView.Type.MORE);
        View hit=more==null?null:(View)more.getParent();
        Rect rect=new Rect();
        return hit!=null&&hit.isShown()&&hit.getGlobalVisibleRect(rect)&&rect.height()>15?hit:null;
    }
    private View icon(View v, IconView.Type type) throws Exception{
        if(v instanceof IconView && read(v,"type")==type)return v;
        if(v instanceof ViewGroup g) for(int i=0;i<g.getChildCount();i++){
            View found=icon(g.getChildAt(i),type); if(found!=null)return found;
        }
        return null;
    }
    private void open(Song target) throws Exception {
        await(() -> visibleRowMore(target.title)!=null,"playlist more "+target.title);
        // On a short display the floating mini-player can cover a row without changing its
        // view-visible rectangle. Bring the actual row above that overlay before the real tap.
        ui(() -> {
            View hit=visibleRowMore(target.title);
            View mini=(View)read(activity,"miniBar");
            android.widget.ScrollView scroll=(android.widget.ScrollView)read(activity,"activePlaylistScroll");
            if(hit!=null && mini!=null && mini.isShown() && scroll!=null){
                int[] h=new int[2],m=new int[2];hit.getLocationOnScreen(h);mini.getLocationOnScreen(m);
                int clearance=Math.round(24*activity.getResources().getDisplayMetrics().density);
                int shift=h[1]+hit.getHeight()-m[1]+clearance;
                if(shift>0)scroll.scrollBy(0,shift);
            }
            return null;
        });
        SystemClock.sleep(250);
        tapView(ui(() -> visibleRowMore(target.title)));
        await(this::settled,"slide settled "+target.title);
    }
    private void verifySheet(boolean isCurrent, boolean inPlaylist) throws Exception {
        ui(() -> {
            NowPlayingActionsSheet card=sheet(); need(card!=null,"shared grouped menu");
            need(card.getBackground() instanceof LabLiquidGlassDrawable,"same native optical glass");
            need(action("沉浸等待时间")==null&&action("切换全览模式")==null&&action("切换收纳模式")==null,"no full-player settings");
            need((action("从该歌单删除")!=null)==inPlaylist,"playlist scope");
            need((action("歌词显示设置")!=null)==isCurrent,"current-only lyric setting");
            need((action("定时关闭")!=null)==isCurrent,"current-only timer");
            need((action("开启桌面歌词")!=null||action("桌面歌词设置")!=null)==isCurrent,"current-only desktop lyric");
            View favorite=action("收藏");
            if(favorite==null)favorite=action("取消收藏");
            View[] quick={favorite,action("下一首播放"),action("加入播放列表"),action("添加到歌单")};
            ViewGroup line=(ViewGroup)favorite.getParent();
            need(line instanceof LinearLayout&&((LinearLayout)line).getOrientation()==LinearLayout.HORIZONTAL&&line.getChildCount()==4,"exactly four equal horizontal actions");
            for(View v:quick) need(v!=null&&v.getParent()==line&&v.getBackground() instanceof RippleDrawable && ((ViewGroup)v).getChildAt(0) instanceof IconView,"bare vector quick button");
            for(String name:List.of("歌曲信息","下载到离线")){
                View v=action(name); need(v instanceof LinearLayout && ((LinearLayout)v).getOrientation()==LinearLayout.HORIZONTAL && v.getParent()!=line && ((ViewGroup)v).getChildAt(0) instanceof IconView,"vertical vector row "+name);
            }
            if(inPlaylist) need(icon(action("从该歌单删除"),IconView.Type.DELETE)!=null,"destructive vector icon");
            TextView title=text(card,isCurrent?current.title:song.title);
            need(title!=null&&title.getLayout()!=null,"title actually measured");
            need(title.getLineCount()<=3&&title.getHeight()>=title.getLayout().getHeight(),"title not clipped");
            Rect bounds=new Rect(); need(card.getGlobalVisibleRect(bounds)&&bounds.height()>=card.getHeight()-2,"panel on screen");
            return null;
        });
    }
    private View action(String name) throws Exception {return desc(overlay(),name);}
    private static View desc(View v,String s){
        if(v.getContentDescription()!=null&&s.contentEquals(v.getContentDescription())&&v.isClickable())return v;
        if(v instanceof ViewGroup g) for(int i=0;i<g.getChildCount();i++){View q=desc(g.getChildAt(i),s);if(q!=null)return q;}
        return null;
    }
    private static TextView text(View v,String s){
        if(v instanceof TextView t&&s.contentEquals(t.getText()))return t;
        if(v instanceof ViewGroup g)for(int i=0;i<g.getChildCount();i++){TextView q=text(g.getChildAt(i),s);if(q!=null)return q;}
        return null;
    }
    private static View byType(View v,Class<?> type){
        if(type.isInstance(v))return v;
        if(v instanceof ViewGroup g)for(int i=0;i<g.getChildCount();i++){View q=byType(g.getChildAt(i),type);if(q!=null)return q;}
        return null;
    }
    private void tap(String name)throws Exception {tapView(ui(() -> action(name)));}
    private void tapView(View v)throws Exception {
        need(v!=null,"missing target");
        Rect rect=ui(() -> {v.requestRectangleOnScreen(new Rect(0,0,v.getWidth(),v.getHeight()),true);Rect r=new Rect();need(v.getGlobalVisibleRect(r),"target is visible");return r;});
        SystemClock.sleep(100);
        rect=ui(() -> {Rect r=new Rect();need(v.getGlobalVisibleRect(r),"target is visible after scroll");return r;});
        long now=SystemClock.uptimeMillis();
        for(int action:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP}){
            MotionEvent e=MotionEvent.obtain(now,SystemClock.uptimeMillis(),action,rect.centerX(),rect.centerY(),0);
            e.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);sendPointerSync(e);e.recycle();
            SystemClock.sleep(45);
        }
    }
    private void back(){sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);}
    private void screenshot(String name)throws Exception{
        SystemClock.sleep(250);Bitmap b=getUiAutomation().takeScreenshot();need(b!=null,"screenshot");
        try(FileOutputStream f=getTargetContext().openFileOutput(name,0)){need(b.compress(Bitmap.CompressFormat.PNG,100,f),"PNG");}finally{b.recycle();}
    }
    private Method method(String name,Class<?>... types)throws Exception {Method m=MainActivity.class.getDeclaredMethod(name,types);m.setAccessible(true);return m;}
    private static Field field(Object o,String name)throws Exception{Field f=o.getClass().getDeclaredField(name);f.setAccessible(true);return f;}
    private static Object read(Object o,String name)throws Exception {return field(o,name).get(o);}
    private <T>T ui(Callable<T> call)throws Exception{AtomicReference<T> r=new AtomicReference<>();AtomicReference<Throwable> e=new AtomicReference<>();runOnMainSync(()->{try{r.set(call.call());}catch(Throwable err){e.set(err);}});if(e.get()!=null)throw new AssertionError(e.get());return r.get();}
    private void await(Callable<Boolean> c,String stage)throws Exception{long stop=SystemClock.elapsedRealtime()+20000;while(SystemClock.elapsedRealtime()<stop){if(Boolean.TRUE.equals(ui(c)))return;SystemClock.sleep(70);}throw new AssertionError("Timeout: "+stage);}
    private static void need(boolean b,String s){if(!b)throw new AssertionError(s);}
}
