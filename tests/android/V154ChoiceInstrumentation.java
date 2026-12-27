package com.xingyu.music.qa;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.ListView;
import android.widget.TextView;
import com.xingyu.music.MainActivity;
import com.xingyu.music.data.LibraryStore;
import com.xingyu.music.agent.*;
import com.xingyu.music.model.Song;
import com.xingyu.music.model.ImportedPlaylist;
import com.xingyu.music.ui.AgentPanel;
import java.io.FileOutputStream;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONObject;

/** Test APK only. Launch on newly provisioned emulator with -e isolated_emulator 1;
 * no provider credentials, no live catalog, no edits to user data or release code. */
public final class V154ChoiceInstrumentation extends Instrumentation {
    MainActivity main;AgentPanel panel;AgentRuntime original,test;boolean allowed,verifyDrawerMotion,verifyUnifiedChoices,verifyReportedLanguage,verifyShortQueue;
    boolean verifyPlaylist, recommendationsOnly, reported161Only;
    volatile boolean queue161, playlist161;
    volatile boolean recommendationsRun;
    volatile int recommendationReads;
    boolean continuation178,batches179,destinations180;
    volatile List<Song> continuationRows;
    volatile boolean playlistRun;
    volatile int newPlaylistWrites, newSongWrites, catalogSearches;
    final List<Song> queue=new ArrayList<>();final List<Song> saved=new ArrayList<>();
    final List<ImportedPlaylist> lists=new ArrayList<>();
    int writes,playlistWrites,queueWrites,timerMinutes,cursor;final StringBuilder report=new StringBuilder();
    @Override public void onCreate(Bundle args){super.onCreate(args);destinations180=args!=null&&"1".equals(args.getString("v180_destinations"));batches179=args!=null&&"1".equals(args.getString("v179_batches"));continuation178=args!=null&&"1".equals(args.getString("v178_continuation"));allowed=args!=null&&"1".equals(args.getString("isolated_emulator"));verifyDrawerMotion=args!=null&&"1".equals(args.getString("v155_motion"));verifyUnifiedChoices=args!=null&&"1".equals(args.getString("v155_choices"));verifyReportedLanguage=args!=null&&"1".equals(args.getString("v156_language"));verifyShortQueue=args!=null&&"1".equals(args.getString("v157_short_queue"));verifyPlaylist=args!=null&&"1".equals(args.getString("v158_playlist"));recommendationsOnly=args!=null&&"1".equals(args.getString("v160_recommend"));reported161Only=args!=null&&"1".equals(args.getString("v161_reported"));start();}
    @Override public void onStart(){
        Bundle result=new Bundle();
        try{
            if(!allowed||!(Build.HARDWARE.contains("ranchu")||Build.HARDWARE.contains("goldfish")||Build.FINGERPRINT.contains("generic")))
                throw new AssertionError("Disposable emulator only");
            Context c=getTargetContext();
            c.getSharedPreferences("lunaxy_onboarding", Context.MODE_PRIVATE).edit().putBoolean("first_run_guide_v1_done",true).commit();
            Intent intent=new Intent(c,MainActivity.class);intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ActivityMonitor monitor=addMonitor(MainActivity.class.getName(),null,false);
            c.startActivity(intent);
            main=(MainActivity)waitForMonitorWithTimeout(monitor,60000L);
            if(main==null)throw new AssertionError("MainActivity did not launch");waitUntil(()->read(main,"agentRuntime")!=null);
            queue.add(new Song("wy","fixture-a","回声","甲·录音室","演示","",86000));
            queue.add(new Song("wy","fixture-b","回声","乙·现场","演示","",95000));
            queue.add(new Song("wy","fixture-c","晨光","丙","演示","",112000));
            lists.add(new ImportedPlaylist("test-diary-studio","晚风","local",new ArrayList<>(),1));
            lists.add(new ImportedPlaylist("test-diary-live","晚风","wy",List.of(queue.get(2)),2));
            AgentEnvironment env=(AgentEnvironment)Proxy.newProxyInstance(AgentEnvironment.class.getClassLoader(),new Class<?>[]{AgentEnvironment.class},(obj,m,args)->{
                if(recommendationsRun){
                    switch(m.getName()){
                        case "agentRecommendations":
                            if(continuationRows!=null){recommendationReads++;return continuationRows;}
                            if(args==null||args.length!=3||!"daily".equals(args[0])||!Integer.valueOf(5).equals(args[1])
                                    ||!"R&B".equalsIgnoreCase(String.valueOf(args[2])))
                                throw new AssertionError("Recommendation did not preserve exact style and count: "+Arrays.toString(args));
                            recommendationReads++;
                            return List.of(recommendation("a","源头回声"),recommendation("b","蓝色地平线"),
                                recommendation("c","夜间留声机"),recommendation("d","散步信号"),recommendation("e","未读情书"));
                        case "agentInsights":return main.agentInsights();
                        case "agentRecent":return List.of(queue.get(0));
                        default:throw new AssertionError("Unexpected port in read-only recommendation: "+m.getName());
                    }
                }
                if(queue161&&"agentSearchCatalog".equals(m.getName()))
                    return List.of(new Song("wy","qa-161-sunny","晴天","周杰伦","合成曲库","",123000));
                if(playlistRun){
                    // No live network. Real Android preferences and production
                    // MainActivity dispatch, create, add and read-back instead
                    // of the earlier in-memory playlist fixtures.
                    switch(m.getName()){
                    case "agentSearchCatalog":{
                        catalogSearches++;
                        if(!playlist161&&!"夜晚 R&B".equals(args[0]))throw new IllegalStateException("theme replaced");
                        return List.of(new Song("wy","qa-158-a","星影","测试甲","曲库样本","",113000),
                            new Song("wy","qa-158-b","夜色","测试乙","曲库样本","",142000),
                            new Song("wy","qa-158-c","微光","测试丙","曲库样本","",127000));
                    }
                    case "agentRecommendations":
                        if(!playlist161||!"daily".equals(args[0])||!Integer.valueOf(5).equals(args[1])
                                ||!"R&B".equals(args[2]))throw new AssertionError("Unbound playlist recommendation");
                        recommendationReads++;
                        return List.of(recommendation("a","源头回声"),recommendation("b","蓝色地平线"),recommendation("c","夜间留声机"));
                    case "agentCategoryRecommendations":return null; // tested separately with tagged fixture rows
                    case "agentPlaylists":return main.agentPlaylists();
                    case "agentRunMusicEdit":main.agentRunMusicEdit((Runnable)args[0]);return null;
                    case "agentCreatePlaylist":newPlaylistWrites++;return main.agentCreatePlaylist((String)args[0]);
                    case "agentAddSongsToPlaylist":newSongWrites++;return main.agentAddSongsToPlaylist((String)args[0],(List<Song>)args[1]);
                    default:throw new IllegalStateException("Unexpected port in themed playlist task: "+m.getName());
                    }
                }
                switch(m.getName()){
                case "agentQueueSnapshot":return new ArrayList<>(queue);
                case "agentPlaybackState":return new JSONObject().put("connected",true).put("queue_index",cursor).put("play_mode",0).put("playing",true)
                    .put("queue_size",queue.size()).put("song",new JSONObject().put("key",queue.get(cursor).key()).put("title",queue.get(cursor).title));
                case "agentStoredFavorites":case "agentFavorites":synchronized(saved){return new ArrayList<>(saved);}
                case "agentSaveFavorites":synchronized(saved){saved.clear();saved.addAll((List<Song>)args[0]);writes++;}return null;
                case "agentPlaylists":return new ArrayList<>(lists);
                case "agentAddSongsToPlaylist":{
                    String id=(String)args[0];List<Song> incoming=(List<Song>)args[1];
                    for(int j=0;j<lists.size();j++){
                        ImportedPlaylist existing=lists.get(j);if(!existing.id.equals(id))continue;
                        List<Song> ordered=new ArrayList<>(incoming);ordered.addAll(existing.songs);
                        lists.set(j,new ImportedPlaylist(existing.id,existing.name,existing.source,ordered,existing.importedAt));
                        playlistWrites++;return new ArrayList<>(lists);
                    }
                    throw new AssertionError("Unexpected playlist id "+id);
                }
                case "agentQueueInsertAt":insertFixture((List<Song>)args[0],(int)args[1]);return null;
                case "agentQueueMove":{Song current=queue.get(cursor);queue.add((int)args[1],queue.remove((int)args[0]));cursor=queue.indexOf(current);queueWrites++;return null;}
                case "agentQueueAdd":insertFixture((List<Song>)args[0],"next".equals(args[1])?cursor+1:queue.size());return null;
                case "agentSetSleepTimerMinutes":timerMinutes=(int)args[0];return null;
                case "agentSleepTimerRemainingMs":return timerMinutes*60000L;
                case "agentIsImmersiveMode":return false;
                case "agentRunMusicEdit":runOnMainSync((Runnable)args[0]);return null;
                default:throw new AssertionError("Unexpected native call "+m.getName());
                }
            });
            waitUntil(()->Boolean.TRUE.equals(read(main,"startupComplete")));
            ui(()->{Method open=main.getClass().getDeclaredMethod("showAgentPanel");open.setAccessible(true);open.invoke(main);
                panel=(AgentPanel)read(main,"agentPanel");original=(AgentRuntime)read(main,"agentRuntime");
                AgentConfigStore config=(AgentConfigStore)read(main,"agentConfig");
                test=new AgentRuntime(c,config,new AgentToolRegistry(c,env));field(main,"agentRuntime").set(main,test);return null;});
            if(destinations180){
                verifyDestinations180();
                result.putString("checks",report.toString());finish(Activity.RESULT_OK,result);return;
            }
            if(batches179){
                verifyBatches179();
                result.putString("checks",report.toString());finish(Activity.RESULT_OK,result);return;
            }
            if(continuation178){
                verifyContinuation178();
                result.putString("checks",report.toString());finish(Activity.RESULT_OK,result);return;
            }
            if(reported161Only){
                verifyReported161();
                result.putString("checks",report.toString());finish(Activity.RESULT_OK,result);return;
            }
            if(recommendationsOnly){
                verifyRecommendationChip();
                result.putString("checks",report.toString());finish(Activity.RESULT_OK,result);return;
            }
            ask();waitUntil(()->read(panel,"choicePanel") instanceof View view && view.getHeight()>0);
            ui(()->{
                View card=(View)read(panel,"choicePanel");View edit=(View)read(panel,"input");
                int[] cardXY=new int[2],inputXY=new int[2];card.getLocationOnScreen(cardXY);edit.getLocationOnScreen(inputXY);
                check(card.getHeight()>0&&cardXY[1]+card.getHeight()<=inputXY[1],"choice docks above input");
                check(!imeOpen(),"showing choice did not open keyboard");
                if(Build.VERSION.SDK_INT>=33)check(card.getBackground().getClass().getSimpleName().equals("LabLiquidGlassDrawable"),"native shader material");
                check(card.getParent()!=null&&card.getVisibility()==View.VISIBLE,"choice visible");return null;
            });
            if(verifyDrawerMotion)verifyDrawer();
            screenshot("v154-choice-idle.png");
            pick(1);screenshot("v154-choice-selected.png");
            check(writes==0,"selection alone never wrote");
            View first=(View)ui(()->read(panel,"choicePanel"));
            ui(()->{findText(first,"确认选择").performClick();return null;});
            if(verifyDrawerMotion){
                waitUntil(()->read(panel,"retiringChoicePanel")==null);
                ui(()->{check(first.getParent()==null,"reverse drawer completes and detaches outgoing view");return null;});
            }
            waitUntil(()->writes==1&&(int)read(main,"agentPendingTurns")==0);
            synchronized(saved){check(saved.size()==1&&saved.get(0).key().equals(queue.get(1).key()),"commit selected exact recording");}
            ui(()->{check(read(panel,"choicePanel")==null&&!imeOpen(),"committing retires choice without keyboard");return null;});
            ask();waitUntil(()->read(panel,"choicePanel") instanceof View view && view.getHeight()>0);pick(0);
            ui(()->{findText((View)read(panel,"choicePanel"),"取消").performClick();return null;});
            waitUntil(()->read(panel,"choicePanel")==null&&(int)read(main,"agentPendingTurns")==0);check(writes==1,"cancel never wrote");
            ask();waitForChoice();pick(0);
            View stale=ui(()->(View)read(panel,"choicePanel"));
            ui(()->{Collections.swap(queue,0,1);findText(stale,"确认选择").performClick();return null;});
            if(verifyUnifiedChoices){
                waitUntil(()->read(panel,"choicePanel") instanceof View view && view!=stale && view.getHeight()>0);
                check(writes==1,"changed queue refreshed choices without performing the old write");
                click("取消");waitForDone();
                ask("从播放队列选几首加入歌单《晚风》");waitForChoice();
                pickOption(1);pickOption(0);click("确认选择");
                waitUntil(()->read(panel,"choicePanel") instanceof View view&&view.getHeight()>0&&options(view).getCount()==2);
                check(playlistWrites==0,"choosing source never guesses either same-name playlist");
                screenshot("v155-choice-playlist.png");
                pickOption(1);click("确认选择");waitForDone();
                ui(()->{
                    check(playlistWrites==1&&lists.get(0).songs.isEmpty()&&lists.get(1).songs.size()==3
                          &&lists.get(1).songs.get(0).key().equals(queue.get(1).key())
                          &&lists.get(1).songs.get(1).key().equals(queue.get(0).key()),
                        "playlist choice resumed the original write exactly once in tap order");
                    return null;
                });
                ask("把队列第3首加入播放队列，再设置30分钟后暂停");waitForChoice();
                View placement=ui(()->(View)read(panel,"choicePanel"));
                int next=ui(()->optionByPrefix(placement,"下一首"));
                check(next>=0&&queueWrites==0&&timerMinutes==0,"queue position choice has no premature write");
                screenshot("v155-choice-placement.png");
                pickOption(next);click("确认选择");waitForDone();
                ui(()->{
                    check(queueWrites==1&&queue.get(1).title.equals("晨光"),"picked placement changed the actual fixture order once");
                    check(timerMinutes==30,"explicit independent timer continued after confirmed queue placement");
                    if(verifyReportedLanguage){
                        TextView heading=findLastText(panel,"本轮回执");
                        check(heading!=null&&heading.getParent() instanceof View,"actual verified multi-goal receipt rendered");
                        final View toggle=(View)heading.getParent();
                        check(toggle.performClick(),"native receipt opens by tapping it");
                        check(!imeOpen(),"tapping the actual receipt does not raise keyboard");
                    }
                    return null;
                });
            }else{
                waitForDone();check(writes==1,"changed queue rejected");
            }
            if(verifyReportedLanguage){
                waitUntil(()->{
                    TextView heading=findLastText(panel,"本轮回执");
                    if(heading==null||!(heading.getParent() instanceof View headingRow)||
                        !(headingRow.getParent() instanceof View receipt))return false;
                    TextView copy=findText(receipt,"复制摘要");
                    return copy!=null&&copy.isShown()&&copy.getHeight()>0;
                });
                ui(()->{check(!imeOpen(),"expanded receipt includes copy without raising keyboard");return null;});
                screenshot("v156-task-receipt.png");
                int oldQueueWrites=queueWrites;
                ui(()->{
                    queue.add(new Song("wy","fixture-d","测试待播","丁","演示","",110000));
                    queue.add(new Song("wy","fixture-e","别问很可怕","戊","演示","",110000));
                    return null;
                });
                final Song active=ui(()->queue.get(cursor));
                ask("把《别问很可怕》排在接下来要播的第三个位置，当前这首别动。");
                waitForDone();
                ui(()->{
                    check(queueWrites==oldQueueWrites+1&&queue.get(cursor)==active&&
                            queue.get(cursor+3).title.equals("别问很可怕")&&queue.stream().filter(x->x.title.equals("别问很可怕")).count()==1,
                        "actual composer paraphrase changes third upcoming once without replacing the active track");
                    return null;
                });
                ui(()->{
                    panel.beginExecution();
                    final View trace=(View)read(panel,"activeTrace");
                    panel.setTaskOutcome("completed");
                    panel.appendAssistant("这是没有工具回执的回复。");
                    check(trace.getContentDescription().toString().startsWith("回复结束")&&
                            !trace.getContentDescription().toString().contains("任务完成"),
                        "zero-tool defensive UI never shows task-complete green");
                    return null;
                });
                final int oldPlaylistWrites=playlistWrites;
                ask("让我从当前播放队列挑两首，加入歌单《晚风》。");
                waitForChoice();pickOption(3);
                ui(()->{
                    TextView confirm=findText((View)read(panel,"choicePanel"),"确认选择");
                    check(confirm!=null&&!confirm.isEnabled()&&confirm.getText().toString().contains("1/2"),
                        "two-song panel does not allow confirmation after only one pick");
                    return null;
                });
                pickOption(0);click("确认选择");
                waitUntil(()->read(panel,"choicePanel") instanceof View view&&view.getHeight()>0&&options(view).getCount()==2);
                check(playlistWrites==oldPlaylistWrites,"exact two-song phrasing reaches the native target picker before any write");
                click("取消");waitForDone();
            }
            if(verifyShortQueue){
                Song requested=new Song("wy","short-target","别问很可怕","J. Sheon","演示","",110000);
                Song current=new Song("wy","short-current","正在播放","甲","演示","",110000);
                Song remaining=new Song("wy","short-pending","唯一待播","乙","演示","",110000);
                ui(()->{queue.clear();queue.addAll(List.of(requested,current,remaining));cursor=1;return null;});
                int unchanged=queueWrites;
                ask("把《别问很可怕》排在接下来要播的第三个位置，当前这首别动。");
                waitForChoice();
                ui(()->{
                    View card=(View)read(panel,"choicePanel");
                    check(options(card).getCount()==2&&optionByPrefix(card,"下一首")>=0&&optionByPrefix(card,"队尾")>=0,
                            "short queue renders two actual placement alternatives");
                    check(queueWrites==unchanged&&queue.equals(List.of(requested,current,remaining))&&queue.get(cursor)==current&&!imeOpen(),
                            "out-of-range ordinal changes neither queue nor playhead before consent");
                    return null;
                });
                screenshot("v157-short-queue.png");
                click("取消");waitForDone();check(queueWrites==unchanged,"cancelling short queue choice leaves it unchanged");
                ask("把《别问很可怕》排在接下来要播的第三个位置，当前这首别动。");
                waitForChoice();
                int tail=ui(()->optionByPrefix((View)read(panel,"choicePanel"),"队尾"));
                pickOption(tail);click("确认选择");waitForDone();
                ui(()->{
                    check(queueWrites==unchanged+1&&queue.equals(List.of(current,remaining,requested))&&queue.get(cursor)==current,
                        "short queue selection writes exact approved tail once, current song unchanged");
                    return null;
                });
            }
            if(verifyPlaylist)verifyPlaylistChip();
            result.putString("checks",report.toString());finish(Activity.RESULT_OK,result);
        }catch(Throwable error){result.putString("failure",android.util.Log.getStackTraceString(error));result.putString("checks",report.toString());finish(Activity.RESULT_CANCELED,result);}
    }
    private static Song recommendation(String id,String title){
        return new Song("wy","qa-rnb-"+id,title,"合成曲库","模拟推荐记录","",123000);
    }
    private static void appendText(View v,StringBuilder out){
        if(v instanceof TextView t)out.append(t.getText()).append('\n');
        if(v instanceof ViewGroup g)for(int i=0;i<g.getChildCount();i++)appendText(g.getChildAt(i),out);
    }
    private List<String> savedLibrarySignature()throws Exception{
        List<String> result=new ArrayList<>();
        for(ImportedPlaylist playlist:freshLists())result.add(playlist.toJson().toString());
        result.add("favorites:"+songKeys(main.agentFavorites()));
        return result;
    }
    private static List<String> songKeys(List<Song> songs){
        List<String> result=new ArrayList<>();
        for(Song song:songs)result.add(song.key());
        return result;
    }
    private void chooseDestination180(String label)throws Exception{
        int row=ui(()->optionByPrefix((View)read(panel,"choicePanel"),label));
        pickOption(row);click("确认选择");waitForDone();
    }
    private List<String> saved180(String title){
        return songKeys(freshLists().stream().filter(p->p.name.equals(title)).findFirst().orElseThrow().songs);
    }
    private void verifyDestinations180()throws Exception{
        check(((AgentConfigStore)read(main,"agentConfig")).apiKey().isEmpty()&&freshLists().isEmpty(),
                "empty emulator with no API key");
        playlistRun=true;
        ui(()->main.agentCreatePlaylist("推荐"));
        SystemClock.sleep(10); // LibraryStore allocates IDs from wall clock milliseconds.
        ui(()->main.agentCreatePlaylist("通勤"));
        check(freshLists().size()==2,"two distinct destination IDs");
        ask("把刚刚推荐的歌曲新建歌单，名叫测试");waitForSettledChoice();
        recommendationsRun=true;
        var five=List.of(recommendation("c","雨后"),recommendation("x","海边的信"),recommendation("b","远行"),
                recommendation("q","春日"),recommendation("e","未读情书"));
        continuationRows=five;
        chooseDestination180("重新推荐 5 首");
        recommendationsRun=false;
        ask("加入歌单");waitForSettledChoice();verifyDrawer();
        check(newSongWrites==0&&newPlaylistWrites==0&&recommendationReads==1,"no edits while picking a destination");
        screenshot("180-picker.png");
        chooseDestination180("通勤 ·");
        check(saved180("通勤").equals(songKeys(five))&&saved180("推荐").isEmpty(),"only selected list gets five in order");
        var two=List.of(recommendation("p","夜航"),recommendation("n","小岛"));
        recommendationsRun=true;continuationRows=two;
        ask("给我两首歌");waitForDone();
        recommendationsRun=false;
        ask("把这几首加入加入歌单，名叫推荐");waitForDone();
        check(saved180("推荐").equals(songKeys(two))&&newSongWrites==2,"direct named write without extra chooser");
        waitUntil(()->read(panel,"revealingAnswer")==null&&read(panel,"activeTrace")==null);
        screenshot("180-named.png");
        ask("这两首歌加入歌单");waitForSettledChoice();
        chooseDestination180("通勤 ·");
        var combined=new ArrayList<>(two);combined.addAll(five);
        check(saved180("通勤").equals(songKeys(combined)),"same two after retry plus previous five");
        ask("新建一个歌单，叫做旅途，然后把这两首歌放进去");waitForDone();
        check(saved180("旅途").equals(songKeys(two))&&newPlaylistWrites==1&&newSongWrites==4&&
                catalogSearches==0&&recommendationReads==2&&queueWrites==0,"create and fill, no rediscovery or queue edits");
    }
    private void verifyBatches179()throws Exception{
        playlistRun=true;
        recommendationsRun=true;
        List<Song> dozen=new ArrayList<>();
        for(int i=1;i<=12;i++)dozen.add(recommendation("batch"+i,"测试曲目 "+i));
        continuationRows=dozen;
        ask("推荐十二首歌");waitForDone();
        recommendationsRun=false;
        ask("把这些新建歌单，名叫推荐");waitForDone();
        var twelve=freshLists().stream().filter(p->p.name.equals("推荐")).findFirst().orElseThrow();
        check(songKeys(twelve.songs).equals(songKeys(dozen))&&recommendationReads==1,"12 visible tracks in stored order");
        waitUntil(()->read(panel,"revealingAnswer")==null&&read(panel,"activeTrace")==null);
        screenshot("179-twelve.png");
        recommendationsRun=true;
        var together=List.of(recommendation("first","初次相遇"),recommendation("more1","夏日轻风"),recommendation("more2","纸飞机"));
        continuationRows=together.subList(0,1);
        ask("推荐一首歌");waitForDone();
        continuationRows=List.of();ask("再推两首");waitForDone();
        continuationRows=together;ask("再推两首");waitForDone();
        recommendationsRun=false;
        ask("把你上面的这三首新建一个歌单，叫做Agent推荐");waitForDone();
        var three=freshLists().stream().filter(p->p.name.equals("Agent推荐")).findFirst().orElseThrow();
        check(songKeys(three.songs).equals(songKeys(together))&&recommendationReads==4&&newPlaylistWrites==2
                &&newSongWrites==2&&catalogSearches==0,"1 + empty + 2 in stored order without rediscovery");
        waitUntil(()->read(panel,"revealingAnswer")==null&&read(panel,"activeTrace")==null);
        screenshot("179-three.png");
        continuationRows=null;
        // Keep both lists. The independent V178 scenario uses its own fresh emulator.
    }
    private void verifyContinuation178()throws Exception{
        final String screen="把你上面的这几首新建一个歌单，叫做Agent推荐，然后把这几首歌放进去";
        recommendationsRun=true;
        ask("给我 5 首 R&B");waitForDone();
        check(recommendationReads==1,"native results");
        recommendationsRun=false;playlistRun=true;
        ask(screen);waitForDone();
        check(newPlaylistWrites==1&&newSongWrites==1&&catalogSearches==0,"exact continuation, no new search");
        var list=freshLists().stream().filter(p->p.name.equals("Agent推荐")).findFirst().orElseThrow();
        check(list.songs.stream().map(s->s.sourceId).collect(java.util.stream.Collectors.toList())
                .equals(List.of("qa-rnb-a","qa-rnb-b","qa-rnb-c","qa-rnb-d","qa-rnb-e")),"stored tracks in order");
        screenshot("178-receipt.png");
        ask(screen);waitForSettledChoice();verifyDrawer();
        screenshot("178-conflict.png");
        click("取消");waitForDone();
        String vague="把这几首安排一下";
        ask(vague);waitForSettledChoice();verifyDrawer();
        ui(()->{
            View card=(View)read(panel,"choicePanel");
            check(options(card).getCount()==3&&read(panel,"answerRevealAnimator")==null,"three choices and stable prompt");
            check(card.getBackground().getClass().getSimpleName().equals("LabLiquidGlassDrawable"),"light mist shader");
            return null;
        });
        pickOption(1);screenshot("178-choices.png");
        click("其他 · 编辑");waitForDone();
        waitUntil(()->vague.equals(panel.inputText())&&((View)read(panel,"input")).hasFocus());
        screenshot("178-edit.png");
        check(newPlaylistWrites==1&&newSongWrites==1&&queueWrites==0,"edit returned original text without sending");
        ask("把这几首安排一下");waitForSettledChoice();
        pickOption(0);click("确认选择");waitForDone();
        check(newPlaylistWrites==1&&newSongWrites==1&&queueWrites==0&&recommendationReads==1,"review is read-only");
    }

    private void verifyRecommendationChip()throws Exception{
        recommendationsRun=true;
        // startupComplete and the playback service bind are independent; do
        // not compare the disconnected sentinel with a later connected state.
        waitUntil(()->main.agentPlaybackState().optBoolean("connected"));
        JSONObject before=main.agentPlaybackState();
        List<String> queueBefore=songKeys(main.agentQueueSnapshot()), libraryBefore=savedLibrarySignature();
        test.restoreConversation(new org.json.JSONArray()
            .put(new JSONObject().put("role","user").put("content","分析最近常听"))
            .put(new JSONObject().put("role","assistant").put("content","我已经读取到本机口味画像。")));
        ui(()->{
            View strip=(View)read(panel,"suggestions");
            TextView chip=findText(strip,"给我 5 首 R&B");
            Rect visible=new Rect();
            check(chip!=null&&chip.isShown()&&chip.isEnabled()&&chip.getGlobalVisibleRect(visible)
                &&chip.performClick(),"tapped real R&B suggestion after restoring a prior analysis");
            return null;
        });
        waitUntil(()->recommendationReads==1&&(int)read(main,"agentPendingTurns")==0);
        waitUntil(()->read(panel,"activeTrace")==null);
        JSONObject task=persistedTask();
        var receipts=task.getJSONArray("receipts");
        boolean recVerified=false;
        for(int i=0;i<receipts.length();i++){
            JSONObject event=receipts.getJSONObject(i);
            if("get_personalized_recommendations".equals(event.optString("name"))
                &&event.optBoolean("success")&&event.optBoolean("verified")&&!event.optBoolean("ignored"))recVerified=true;
            check(!event.optBoolean("write"),"no write receipt in read-only recommendation");
        }
        check(recVerified&&"done".equals(task.optString("phase"))&&"给我 5 首 R&B".equals(task.optString("goal")),
            "real Android Agent query verified the R&B recommendation");
        ui(()->{
            StringBuilder rendered=new StringBuilder();
            appendText((View)read(panel,"messages"),rendered);
            String text=rendered.toString();
            check(List.of("源头回声","蓝色地平线","夜间留声机","散步信号","未读情书").stream().allMatch(text::contains)
                &&!text.contains("没有取得这项操作的授权")&&!text.contains("模型回复达到长度上限")
                &&read(panel,"choicePanel")==null&&!imeOpen(),"five fixture tracks render without asking for write permission");
            return null;
        });
        JSONObject after=main.agentPlaybackState();
        check(writes==0&&queueWrites==0&&playlistWrites==0,"no explicit playback or library mutation port called");
        check(libraryBefore.equals(savedLibrarySignature()),"recommendation did not change saved playlists or favorites");
        check(after.optBoolean("connected")&&before.optBoolean("playing")==after.optBoolean("playing")
             &&before.optString("song","").equals(after.optString("song",""))
             &&before.optInt("queue_index",-1)==after.optInt("queue_index",-1)
             &&queueBefore.equals(songKeys(main.agentQueueSnapshot())),
             "recommendation did not change current playback or native queue");
        check(true,"recommendation did not alter playback or library");
        screenshot("v160-rnb-after-analysis.png");
    }
    private void verifyReported161()throws Exception{
        final Song active=queue.get(0);
        queue161=true;
        ask("把周杰伦的《晴天》放到当前歌曲之后的第 3 个待播位置。别切歌，操作后告诉我它实际排第几。");
        waitForDone();
        waitUntil(()->read(panel,"revealingAnswer")==null&&read(panel,"activeTrace")==null);
        ui(()->{
            check(queueWrites==1&&queue.size()==4&&queue.get(cursor)==active
                &&"qa-161-sunny".equals(queue.get(cursor+3).sourceId),"reported queue wording places exact song third without cutting playback");
            StringBuilder rendered=new StringBuilder();
            appendText((View)read(panel,"messages"),rendered);
            check(rendered.toString().replaceAll("\\s+","").contains("距当前曲目3首"),"receipt names actual offset three: "+rendered);
            return null;
        });
        check("done".equals(persistedTask().optString("phase")),"actual queue goal was completed only on verified offset");
        screenshot("v161-queue-offset.png");
        ask("不是后三个吗，怎么变成下一首了");
        waitForDone();
        waitUntil(()->read(panel,"revealingAnswer")==null&&read(panel,"activeTrace")==null);
        ui(()->{
            check(queueWrites==1&&queue.get(cursor)==active&&"qa-161-sunny".equals(queue.get(cursor+3).sourceId),
                "reported contextual follow-up rechecks and does not write");
            StringBuilder rendered=new StringBuilder();
            appendText((View)read(panel,"messages"),rendered);
            check(!rendered.toString().contains("没有取得这项操作的授权")
                &&rendered.toString().replaceAll("\\s+","").contains("待播第3首"),
                "reported follow-up reads third upcoming without generic denial: "+rendered);
            return null;
        });
        queue161=false;

        ImportedPlaylist existing=ui(()->{
            main.agentCreatePlaylist("夜晚 R&B");
            ImportedPlaylist p=freshLists().stream().filter(l->"夜晚 R&B".equals(l.name)).findFirst().orElseThrow();
            main.agentAddSongsToPlaylist(p.id,List.of(recommendation("seed","原有歌曲")));
            return freshLists().stream().filter(l->p.id.equals(l.id)).findFirst().orElseThrow();
        });
        final List<String> before=songKeys(queue);
        waitUntil(()->main.agentPlaybackState().optBoolean("connected"));
        final JSONObject playbackBefore=main.agentPlaybackState();
        playlistRun=true;playlist161=true;
        ask("推荐几首适合夜晚听的 R&B，让我点选。选完后，把选中的歌加到「夜晚 R&B」歌单。如果已有同名歌单，就用已有的，不要重复创建，也不要播放。");
        waitForSettledChoice();
        check(newPlaylistWrites==0&&newSongWrites==0&&freshLists().size()==1&&recommendationReads==1
                &&existing.toJson().toString().equals(freshLists().get(0).toJson().toString()),
            "reported recommendation opens native picker before any write");
        ui(()->{
            View card=(View)read(panel,"choicePanel");
            check(options(card).getCount()>=2&&!imeOpen(),"reported native picker has real fixture options and no keyboard");
            return null;
        });
        int targetOption=ui(()->{
            ListView rows=options((View)read(panel,"choicePanel"));
            for(int i=0;i<rows.getCount();i++)
                if(String.valueOf(rows.getItemAtPosition(i)).contains("源头回声"))return i;
            throw new AssertionError("Fixture recording missing from rendered picker");
        });
        pickOption(targetOption);
        check(newSongWrites==0&&newPlaylistWrites==0,"reported picker selection alone does not write");
        screenshot("v161-playlist-picker.png");
        click("确认选择");waitForDone();
        List<ImportedPlaylist> result=freshLists();
        if(!(result.size()==1&&existing.id.equals(result.get(0).id)&&newPlaylistWrites==0&&newSongWrites==1
            &&result.get(0).songs.size()==2&&songKeys(result.get(0).songs).containsAll(songKeys(existing.songs))
            &&result.get(0).songs.stream().anyMatch(s->"qa-rnb-a".equals(s.sourceId))))
            throw new AssertionError("Wrong verified playlist state after selecting named row: "+result.stream()
                .map(l->l.name+" "+l.id+" "+l.songs.stream().map(s->s.sourceId).toList()).toList()
                +"; create="+newPlaylistWrites+" add="+newSongWrites+" task="+persistedTask());
        check(true,"reported choice writes exact existing list and preserves old songs");
        check("done".equals(persistedTask().optString("phase")),"actual playlist goal completed after persisted readback");
        JSONObject playbackAfter=main.agentPlaybackState();
        check(queueWrites==1&&before.equals(songKeys(queue))&&queue.get(cursor)==active
              &&playbackBefore.optBoolean("playing")==playbackAfter.optBoolean("playing")
              &&playbackBefore.optString("song").equals(playbackAfter.optString("song")),
            "reported playlist request does not change playback or queue");
        screenshot("v161-playlist-done.png");
    }

    private static final String CHIP="创建一个夜晚 R&B 歌单";
    private void tapPlaylistChip()throws Exception{
        waitUntil(()->read(panel,"activeTrace")==null&&read(panel,"retiringChoicePanel")==null
                &&((View)read(panel,"suggestions")).isShown()&&(int)read(main,"agentPendingTurns")==0);
        ui(()->{
            android.widget.HorizontalScrollView strip=(android.widget.HorizontalScrollView)read(panel,"suggestions");
            strip.scrollTo(strip.getChildAt(0).getWidth(),0);
            TextView chip=findText(strip,CHIP);
            Rect visible=new Rect();
            check(chip!=null&&chip.getText().toString().equals(CHIP)&&chip.getGlobalVisibleRect(visible)
                &&chip.isEnabled()&&chip.performClick(),"tapped real built-in themed playlist chip");
            return null;
        });
        waitForSettledChoice();
    }
    private JSONObject persistedTask()throws Exception{
        String raw=getTargetContext().getSharedPreferences("lunaxy_agent_state_v151",Context.MODE_PRIVATE).getString("task","{}");
        return new JSONObject(raw);
    }
    private List<ImportedPlaylist> freshLists(){return new LibraryStore(getTargetContext()).playlists();}
    private void verifyPlaylistChip()throws Exception{
        check(((AgentConfigStore)read(main,"agentConfig")).apiKey().isEmpty()&&freshLists().isEmpty(),
            "disposable key-free empty Android LibraryStore");
        playlistRun=true;
        JSONObject before=main.agentPlaybackState();
        int previousQueueWrites=queueWrites;
        List<Song> original=new ArrayList<>(queue);
        int active=cursor;
        tapPlaylistChip();
        check(newPlaylistWrites==0&&newSongWrites==0&&catalogSearches==1&&freshLists().isEmpty()
              &&"waiting_confirmation".equals(persistedTask().optString("phase")),"real chip reaches native picker before any write");
        ui(()->{
            View card=(View)read(panel,"choicePanel");
            ListView list=options(card);
            TextView header=findText(card,"选择歌曲，新建《夜晚 R&B》");
            TextView confirm=findText(card,"确认选择");
            Rect shown=new Rect();
            check(header!=null&&header.getGlobalVisibleRect(shown)&&shown.height()==header.getHeight()
                  &&list.getCount()==3&&list.getItemAtPosition(2).toString().contains("微光")
                  &&confirm!=null&&!confirm.isEnabled()&&!imeOpen(),"settled themed picker has full heading, three candidates, no keyboard");
            return null;
        });
        click("取消");waitForDone();
        check(freshLists().isEmpty()&&newPlaylistWrites==0&&newSongWrites==0,"cancelling themed picker leaves Android library empty");
        tapPlaylistChip();
        pickOption(2);pickOption(0);
        check(freshLists().isEmpty()&&newPlaylistWrites==0&&newSongWrites==0,"toggling candidates cannot create an empty playlist");
        screenshot("v158-playlist-pick.png");
        click("确认选择");waitForDone();
        waitUntil(()->read(panel,"retiringChoicePanel")==null&&read(panel,"activeTrace")==null);
        List<ImportedPlaylist> rows=freshLists();
        check(rows.size()==1&&newPlaylistWrites==1&&newSongWrites==1&&"夜晚 R&B".equals(rows.get(0).name)
                &&"local".equals(rows.get(0).source)&&rows.get(0).songs.size()==2
                &&"qa-158-c".equals(rows.get(0).songs.get(0).sourceId)&&"qa-158-a".equals(rows.get(0).songs.get(1).sourceId),
            "fresh Android LibraryStore readback: local theme, one create, one add, exact C then A");
        JSONObject task=persistedTask();
        org.json.JSONArray receipts=task.getJSONArray("receipts");
        String[] expected={"search_music_catalog","create_playlist","add_songs_to_playlist","get_playlist"};
        check("done".equals(task.optString("phase"))&&CHIP.equals(task.optString("goal"))&&receipts.length()==expected.length,
            "actual chip finished only with four stored receipts");
        for(int i=0;i<expected.length;i++){
            JSONObject event=receipts.getJSONObject(i);
            check(expected[i].equals(event.optString("name"))&&event.optBoolean("verified")&&event.optBoolean("success")
                &&!event.optBoolean("ignored"),"verified "+expected[i]);
        }
        SystemClock.sleep(1000);
        screenshot("v158-playlist-done.png");
        tapPlaylistChip();

        pickOption(1);
        check(newPlaylistWrites==1&&newSongWrites==1,"selecting a missing song does not write before confirmation");
        click("确认选择");waitForDone();
        List<ImportedPlaylist> again=freshLists();
        check(again.size()==1&&newPlaylistWrites==1&&newSongWrites==2&&again.get(0).id.equals(rows.get(0).id)
                &&again.get(0).songs.size()==3
                &&"qa-158-b".equals(again.get(0).songs.get(0).sourceId)
                &&"qa-158-c".equals(again.get(0).songs.get(1).sourceId)
                &&"qa-158-a".equals(again.get(0).songs.get(2).sourceId)
                &&"done".equals(persistedTask().optString("phase")),
            "existing exact playlist goal resumes through add and readback with same ID and existing order");
        var reuse=persistedTask().getJSONArray("receipts");
        String[] reuseExpected={"search_music_catalog","get_playlist","add_songs_to_playlist","get_playlist"};
        check(reuse.length()==reuseExpected.length,"reuse records observed and written events separately");
        for(int i=0;i<reuseExpected.length;i++){
            JSONObject event=reuse.getJSONObject(i);
            check(reuseExpected[i].equals(event.optString("name"))&&event.optBoolean("verified")&&event.optBoolean("success")
                &&!event.optBoolean("ignored"),"reuse verified "+reuseExpected[i]);
        }
        waitUntil(()->read(panel,"retiringChoicePanel")==null&&read(panel,"activeTrace")==null);
        screenshot("v159-playlist-reused.png");
        tapPlaylistChip();pickOption(1);click("确认选择");waitForDone();
        check(newPlaylistWrites==1&&newSongWrites==2&&"done".equals(persistedTask().optString("phase"))
                &&freshLists().get(0).toJson().toString().equals(again.get(0).toJson().toString()),
            "already present exact song is verified on replay without another write");
        JSONObject after=main.agentPlaybackState();
        check(queueWrites==previousQueueWrites&&queue.equals(original)&&active==cursor&&
              before.optBoolean("playing")==after.optBoolean("playing")&&before.optInt("queue_index",-1)==after.optInt("queue_index",-1)
              &&before.optInt("queue_size",0)==after.optInt("queue_size",0)&&before.optString("song","").equals(after.optString("song","")),
            "playlist-only task leaves player and queue untouched");
    }
    private void waitForSettledChoice()throws Exception{
        waitUntil(()->read(panel,"choicePanel") instanceof View v&&v.isShown()&&v.getHeight()>0&&v.getClipBounds()==null
                &&(float)read(v,"revealFraction")>=.999f&&(int)read(main,"agentPendingTurns")==0);
    }
    private void verifyDrawer()throws Exception{
        waitUntil(()->((View)read(panel,"choicePanel")).getClipBounds()==null);
        ui(()->{
            View card=(View)read(panel,"choicePanel"),edit=(View)read(panel,"input");
            int[] before=new int[2],after=new int[2];edit.getLocationOnScreen(before);
            int height=card.getHeight();
            Method render=card.getClass().getDeclaredMethod("applyReveal",float.class);
            render.setAccessible(true);
            render.invoke(card,.25f);Rect quarter=card.getClipBounds();
            render.invoke(card,.75f);Rect threeQuarters=card.getClipBounds();
            check(quarter.top>threeQuarters.top&&quarter.bottom==height&&threeQuarters.bottom==height,
                "drawer reveals from one unchanged bottom edge");
            check(quarter.height()==Math.round(height*.25f)&&threeQuarters.height()==Math.round(height*.75f),
                "Android draws intermediate clip geometry");
            edit.getLocationOnScreen(after);
            check(Arrays.equals(before,after)&&card.getScaleY()==1f&&card.getScaleX()==1f&&!imeOpen(),
                "opening preserves composer, text scale and keyboard");
            render.invoke(card,1f);check(card.getClipBounds()==null,"settled drawer releases clip");
            return null;
        });
    }
    private void ask()throws Exception{ask("收藏播放队列里的《回声》");}
    private void ask(String message)throws Exception{
        ui(()->{panel.setInputText(message);View send=desc(panel,"发送给 Agent");check(send!=null,"found real composer send");send.performClick();return null;});
    }
    private void waitForChoice()throws Exception{
        waitUntil(()->read(panel,"choicePanel") instanceof View view && view.getHeight()>0);
    }
    private void waitForDone()throws Exception{
        waitUntil(()->read(panel,"choicePanel")==null&&(int)read(main,"agentPendingTurns")==0);
    }
    private void click(String label)throws Exception{
        ui(()->{TextView v=findText((View)read(panel,"choicePanel"),label);check(v!=null&&v.isEnabled(),"found available "+label);v.performClick();return null;});
    }
    private static ListView options(View view){return (ListView)byType(view,ListView.class);}
    private static int optionByPrefix(View view,String prefix){
        ListView list=options(view);
        if(list==null)return -1;
        for(int i=0;i<list.getCount();i++)if(String.valueOf(list.getItemAtPosition(i)).startsWith(prefix))return i;
        return -1;
    }
    private void pickOption(int pos)throws Exception{
        ui(()->{ListView list=options((View)read(panel,"choicePanel"));
            check(list!=null&&pos>=0&&pos<list.getCount(),"found parsed native option "+pos);
            list.performItemClick(list.getChildAt(pos),pos,list.getItemIdAtPosition(pos));return null;});
    }
    private void insertFixture(List<Song> tracks,int insertion){
        Song current=queue.get(cursor);
        int index=insertion;
        for(Song s:tracks){
            int old=-1;for(int i=0;i<queue.size();i++)if(s.key().equals(queue.get(i).key())){old=i;break;}
            if(old>=0){queue.remove(old);if(old<index)index--;}
            queue.add(index++,s);
        }
        cursor=queue.indexOf(current);queueWrites++;
    }
    private void pick(int at)throws Exception{
        ui(()->{View card=(View)read(panel,"choicePanel");ListView list=(ListView)byType(card,ListView.class);
            check(list!=null&&list.getCount()==2,"two real same-title options");
            list.performItemClick(list.getChildAt(at),at,list.getItemIdAtPosition(at));return null;});
    }
    private boolean imeOpen(){WindowInsets wi=main.getWindow().getDecorView().getRootWindowInsets();return Build.VERSION.SDK_INT>=30&&wi!=null&&wi.isVisible(WindowInsets.Type.ime());}
    private void screenshot(String filename)throws Exception{
        if(ui(()->read(panel,"choicePanel")!=null))waitForSettledChoice();
        SystemClock.sleep(300);Bitmap b=getUiAutomation().takeScreenshot();
        if(b!=null)try(FileOutputStream f=getTargetContext().openFileOutput(filename,0)){b.compress(Bitmap.CompressFormat.PNG,100,f);b.recycle();}
    }
    private static Field field(Object o,String name)throws Exception{Field f=o.getClass().getDeclaredField(name);f.setAccessible(true);return f;}
    private static Object read(Object o,String name)throws Exception{return field(o,name).get(o);}
    private <T>T ui(Callable<T> action)throws Exception{AtomicReference<T> v=new AtomicReference<>();AtomicReference<Throwable> t=new AtomicReference<>();runOnMainSync(()->{try{v.set(action.call());}catch(Throwable ex){t.set(ex);}});if(t.get()!=null)throw new AssertionError(t.get());return v.get();}
    private void waitUntil(Callable<Boolean> condition)throws Exception{long limit=SystemClock.elapsedRealtime()+90000;while(SystemClock.elapsedRealtime()<limit){if(Boolean.TRUE.equals(ui(condition)))return;SystemClock.sleep(80);}throw new AssertionError("timeout: "+report);}
    private void check(boolean ok,String label){if(!ok)throw new AssertionError(label);report.append(label).append("; ");}
    private static View desc(View v,String desc){if(desc.contentEquals(v.getContentDescription()==null?"":v.getContentDescription()))return v;if(v instanceof ViewGroup g)for(int i=0;i<g.getChildCount();i++){View q=desc(g.getChildAt(i),desc);if(q!=null)return q;}return null;}
    private static View byType(View v,Class<?> type){if(type.isInstance(v))return v;if(v instanceof ViewGroup g)for(int i=0;i<g.getChildCount();i++){View q=byType(g.getChildAt(i),type);if(q!=null)return q;}return null;}
    private static TextView findLastText(View v,String text){if(v instanceof ViewGroup g)for(int i=g.getChildCount()-1;i>=0;i--){TextView t=findLastText(g.getChildAt(i),text);if(t!=null)return t;}if(v instanceof TextView t&&t.getText().toString().startsWith(text))return t;return null;}
    private static TextView findText(View v,String text){if(v instanceof TextView t&&t.getText().toString().startsWith(text))return t;if(v instanceof ViewGroup g)for(int i=0;i<g.getChildCount();i++){TextView t=findText(g.getChildAt(i),text);if(t!=null)return t;}return null;}
}
