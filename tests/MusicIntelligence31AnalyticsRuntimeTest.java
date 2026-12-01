import com.xingyu.music.data.ListeningAnalytics;
import java.util.ArrayList;
import java.util.List;

/** Standalone Java behavior tests; no Android SDK or API calls needed. */
public final class MusicIntelligence31AnalyticsRuntimeTest {
    private static final long D=ListeningAnalytics.DAY_MS;
    private static long now=1_900_000_000_000L;
    private static int passed=0;
    private static void assertTrue(boolean v,String label) {
        if (!v) throw new AssertionError(label);
        System.out.println("PASS " + label); passed++;
    }
    private static void event(List<ListeningAnalytics.Event> input,String type,String key,
                              String title,String artist,long delta,long ageMs) {
        input.add(new ListeningAnalytics.Event(type,key,title,artist,delta,now-ageMs));
    }
    public static void main(String[] args) {
        List<ListeningAnalytics.Event> events=new ArrayList<>();
        // Same commercial recording across two providers must merge by title + artist.
        for (int i=0;i<5;i++) {
            String key=i%2==0?"netease:1":"qqmusic:10";
            event(events,"play_start",key,"我不配","周杰伦",0L,i*D/3);
            event(events,"progress",key,"我不配","周杰伦",150_000L,i*D/3);
            event(events,"complete",key,"我不配","周杰伦",0L,i*D/3);
        }
        event(events,"play_start","qqmusic:2","不想听","歌手乙",0L,D/2);
        event(events,"skip","qqmusic:2","不想听","歌手乙",0L,D/2);
        // Library changes must not count as listens.
        for (int i=0;i<30;i++) event(events,"favorite_add","x","收藏但没听过","其他歌手",0L,D/2);
        // Older comparison window.
        event(events,"play_start","old","我不配","周杰伦",0L,9*D);
        event(events,"progress","old","我不配","周杰伦",60_000L,9*D);
        event(events,"play_start","b","心里想","歌手丙",0L,2*D);
        event(events,"progress","b","心里想","歌手丙",80_000L,2*D);
        ListeningAnalytics.Report result=ListeningAnalytics.analyze(events,now,7,8,false);
        assertTrue(result.days==7,"seven-day window");
        assertTrue(result.startCount==7,"only real play_start events counted");
        assertTrue(result.topTracks.size()==2,"skip-only and favorite-only excluded");
        assertTrue(result.topTracks.get(0).title.equals("我不配"),"top truly listened song");
        assertTrue(result.topTracks.get(0).starts==5,"cross-platform equivalent song merged");
        assertTrue(result.topTracks.get(0).completes==5,"completion events counted");
        assertTrue(result.topTracks.get(0).listenedMs==750_000L,"actual listening milliseconds accumulated");
        assertTrue(result.topTracks.get(0).previousStarts==1,"previous window baseline present");
        assertTrue(result.topTracks.get(0).trend.equals("rising") || result.topTracks.get(0).trend.equals("new_in_window"),"recent popularity trend");
        assertTrue(!result.topTracks.get(0).artist.isEmpty(),"artist present");
        assertTrue(result.evidenceLevel.equals("low"),"honest low-sample coverage estimate");
        ListeningAnalytics.Report empty=ListeningAnalytics.analyze(new ArrayList<>(),now,30,10,false);
        assertTrue(empty.evidenceLevel.equals("low") && empty.topTracks.isEmpty(),"empty history no fabricated preference");
        ListeningAnalytics.Report capped=ListeningAnalytics.analyze(events,now,7,1,true);
        assertTrue(capped.topTracks.size()==1 && capped.truncated,"size budget and truncation reported");
        event(events,"progress","f","未来记录","测试",100000L,-D);
        ListeningAnalytics.Report noFuture=ListeningAnalytics.analyze(events,now,7,10,false);
        assertTrue(noFuture.uniqueTracks==2,"future timestamps ignored");
        System.out.println("TOTAL_PASS=" + passed);
    }
}
