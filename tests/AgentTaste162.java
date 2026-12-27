package com.xingyu.music.agent;

import android.content.Context;
import com.xingyu.music.agent.AgentTasteFeedback.*;
import com.xingyu.music.model.Song;
import java.time.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.json.JSONArray;
import org.json.JSONObject;

/** No model, no credentials. Only OS persistence, player and catalog ports are fixtures. */
final class AgentTaste162 implements AgentRuntime.Listener {
    static final class Catalog extends FakeMusicEnv {
        int reads,categories;
        String requested;
        List<Song> extra=List.of(),keywords=List.of();
        boolean disconnected;
        @Override public List<Song> agentRecommendations(String mode,int limit,String style){
            if(disconnected)throw new IllegalStateException("offline");
            reads++;requested=style;return agentRecommendations(mode,limit);
        }
        @Override public CategoryTracks agentCategoryRecommendations(String style){
            categories++;return new CategoryTracks("R&B/Soul","19",extra);
        }
        @Override public List<Song> agentSearchCatalog(String query,int count){searchCalls++;return keywords;}
    }
    final Context context=new Context();
    final Catalog env=new Catalog();
    final AgentToolRegistry registry=new AgentToolRegistry(context,env);
    final AgentRuntime runtime=new AgentRuntime(context,new AgentConfigStore(),registry);
    final AgentTasteFeedback store=runtime.feedback();
    final String ask="给我 3 首 R&B";
    Offer offer;String answer,status;

    public void onTaskOutcome(String s){status=s;}
    public void onToolStart(String name,String args){}
    public void onToolResult(String name,boolean ok,String result){}
    public void onStatus(String s){}
    public void onAssistant(String s){answer=s;}
    public void onError(String s){answer=s;}
    public void onRecommendations(Offer o){offer=o;}
    void turn(String goal)throws Exception{
        offer=null;status=answer=null;
        runtime.sendCancellable(goal,this).get(10,TimeUnit.SECONDS);
    }
    void expect(boolean ok,String reason){
        if(!ok)throw new AssertionError(reason+": "+status+" "+answer+" "+offer);
    }
    static Song song(String id,String title,String artist,String album){
        return new Song("wy",id,title,artist,album,"",150000);
    }
    void verify()throws Exception{
        env.discoveries.clear();
        Song a=song("1","蓝色","甲","专辑"), b=song("2","春天","乙","专辑"),
            c=song("3","蓝色","丙","专辑"),d=song("4","夜色","甲","专辑"),
            alt=song("5","蓝色","甲","其他元数据");
        env.discoveries.addAll(List.of(a,b,c,d,alt));
        turn(ask);
        expect(offer!=null&&offer.items().size()==3&&offer.items().get(0).artist().equals("甲")
                &&offer.items().get(0).style().equals("R&B")&&store.rules().isEmpty(),"initial offer");
        Item seed=offer.items().get(0);
        store.add(seed,Action.MUTE,Scope.NEXT);
        turn("再推两首R&B");
        expect(offer!=null&&offer.filtered()&&offer.items().isEmpty()&&store.rules().isEmpty(),"muted continuation needs an empty feedback card");
        turn("播放刚推荐的第1首");
        expect(env.playbackChanges==0,"muted continuation revived earlier play authority");
        store.add(seed,Action.MORE,Scope.NEXT);
        turn("查看当前播放队列");
        expect(offer==null&&store.rules().size()==1,"queue view consumed the request or forged a card");
        turn(ask);
        expect(offer.items().get(0).title().equals("夜色")&&answer.contains("1. **夜色**")
                &&offer.items().get(2).artist().equals("丙")&&store.rules().isEmpty(),"one-shot rank/ordinal");
        turn(ask);
        expect(offer.items().get(0).equals(seed),"spent one-shot repeated");
        Rule once=store.add(seed,Action.HIDE_TRACK,Scope.NEXT);
        expect(new AgentTasteFeedback(context).rules().isEmpty(),"one-shot persisted");
        Rule fixed=store.change(once,Scope.ALWAYS);
        expect(new AgentTasteFeedback(context).rules().equals(List.of(fixed)),"explicit lasting change not durable");
        try{store.remove(once);throw new AssertionError("stale editor allowed");}catch(IllegalStateException ok){}
        turn(ask);
        expect(offer.items().size()==3&&offer.items().get(0).artist().equals("乙")
                &&offer.items().get(1).artist().equals("丙")&&offer.items().get(2).artist().equals("甲")
                &&offer.filtered(),"song-only filter blocked same title by other artist or entire artist");
        env.discoveries.clear();
        env.extra=List.of(a,alt,b);env.keywords=List.of(alt,c);
        turn(ask);
        expect("partial".equals(status)&&offer.items().size()==2&&offer.items().get(0).style().equals("R&B")
                &&offer.items().get(1).style().isEmpty()&&answer.contains("曲风未核实")&&!answer.contains("— 甲"),
                "filtered category or keyword fallback bypass / invented tag");
        Rule night=store.add(seed,Action.MUTE,Scope.NIGHT);
        Rule next=store.add(seed,Action.MORE,Scope.NEXT);
        int reads=env.reads,search=env.searchCalls,extra=env.categories;
        turn(ask);
        expect(offer!=null&&offer.items().isEmpty()&&"rejected".equals(status)&&answer.contains("避开 R&B")
                &&store.rules().contains(next)
                &&reads==env.reads&&search==env.searchCalls&&extra==env.categories,"mute leaked via fallback");
        turn("播放刚推荐的第1首");
        expect(env.playbackChanges==0,"muted list left previous ordinal playable");
        JSONObject lookup=new JSONObject(registry.execute("search_music_catalog",new JSONObject().put("query","蓝色")));
        expect(lookup.getJSONArray("tracks").length()==2,"preference blocked explicit catalog search");
        store.remove(night);store.remove(fixed);
        env.extra=List.of();env.keywords=List.of();
        turn(ask);
        expect(offer==null&&store.rules().contains(next),"empty catalog consumed NEXT");
        env.disconnected=true;env.keywords=List.of(c);
        turn(ask);
        expect(offer!=null&&offer.items().size()==1&&store.rules().isEmpty(),"keyword fallback did not consume NEXT");
        env.disconnected=false;
        Rule onceMute=store.add(seed,Action.MUTE,Scope.NEXT);
        turn(ask);
        expect(offer!=null&&offer.items().isEmpty()&&!store.rules().contains(onceMute),"one-shot mute kept blocking");
        store.add(seed,Action.MORE,Scope.NEXT);
        env.discoveries.addAll(List.of(a,b,c,d));
        turn("给我 3 首歌");
        expect("R&B".equals(env.requested)&&offer.items().get(0).title().equals("夜色"),"hint not passed to engine");
        store.add(seed,Action.MORE,Scope.NEXT);
        runtime.restoreConversation(new JSONArray());
        turn(ask);
        expect(offer.items().get(0).equals(seed)&&store.rules().isEmpty(),"cross-session one-shot");
        env.agentPlaybackAction("next");
        expect(store.rules().isEmpty(),"skip persisted a dislike");
        expect(env.playbackChanges==1&&env.favoriteWrites==0&&env.writes==0&&env.playlistWrites==0&&env.timer==0,
                "feedback caused a playback/library change");
        System.out.println("PASS V162 feedback: native cards, one-shot rerank, same-title disambiguation, permanent edit/readback, blocked category+keyword fallback, target search bypass, no player or library changes");
    }
    void timing()throws Exception{
        ZoneId zone=ZoneId.of("Asia/Shanghai");
        Item seed=new Item("夜色","甲","R&B");
        Instant start=Instant.parse("2026-12-13T13:12:00Z"),end=Instant.parse("2026-12-13T22:00:00Z");
        AgentTasteFeedback atNight=new AgentTasteFeedback(context,Clock.fixed(start,zone));
        Rule mute=atNight.add(seed,Action.MUTE,Scope.NIGHT);
        expect(mute.end()==end.toEpochMilli(),"wrong local cutoff");
        AgentTasteFeedback afterMidnight=new AgentTasteFeedback(context,Clock.fixed(end.minusSeconds(1),zone));
        expect(afterMidnight.begin().muted("RnB"),"lost mute at midnight");
        expect(!new AgentTasteFeedback(context,Clock.fixed(end,zone)).begin().muted("R&B"),"mute survived expiry");
        afterMidnight.remove(mute);
        Rule boost=store.add(seed,Action.MORE,Scope.ALWAYS);
        List<Song> boosted=store.begin().rank(env.discoveries,"R&B",5);
        expect(boosted.stream().anyMatch(song->song.title.equals("夜色")),"positive lasting boost became permanent dislike");
        store.remove(boost);
        Rule one=store.add(seed,Action.HIDE_TRACK,Scope.NEXT);
        AgentTasteFeedback.Pass before=store.begin();
        Rule replacement=store.change(one,Scope.ALWAYS);
        before.rank(env.discoveries,"R&B",5);before.finish(null);
        expect(store.rules().equals(List.of(replacement)),"late completion consumed edited rule");
        store.remove(replacement);
        store.add(new Item("春天","乙",""),Action.MUTE,Scope.NEXT);
        AgentTasteFeedback.Pass genreless=store.begin();
        List<Song> result=genreless.rank(env.discoveries,"",5);
        expect(result.size()==3&&result.stream().noneMatch(s->s.artist.equals("乙")),"artist fallback");
        genreless.finish(null);
        expect(store.rules().isEmpty(),"one-shot active after consumption");
        System.out.println("PASS V162 feedback: local dawn across midnight, stale versions, no implicit scope promotion, artist-only fallback when no genre evidence");
    }
    public static void main(String[] args)throws Exception{
        AgentTaste162 t=new AgentTaste162();
        try{t.verify();t.timing();}finally{t.runtime.shutdown();}
    }
}
