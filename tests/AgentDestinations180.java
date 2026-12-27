package com.xingyu.music.agent;

import java.util.*;
import com.xingyu.music.model.ImportedPlaylist;
import com.xingyu.music.model.Song;
import static com.xingyu.music.agent.AgentNativeWire157.*;
import static com.xingyu.music.agent.PlaylistCreation158.keys;

/** Replays both V179 phone reports through the host, model decoder and LibraryStore. */
final class AgentDestinations180 {
    static final String NAMED="把这几首加入加入歌单，名叫推荐";
    static final String RETRY="这两首歌加入歌单";
    static final List<String> ADD=List.of("get_playlist","add_songs_to_playlist","get_playlist");
    static void seed(PlaylistCreation158 t,String id,String name,String source){
        t.env.store().savePlaylist(new ImportedPlaylist(id,name,source,List.of(FakeMusicEnv.song("old")),77L));
    }
    static int row(PlaylistCreation158 t,String name){
        t.check(t.form!=null&&t.form.title.contains("歌单")&&!t.form.multiple,"destination card missing");
        for(int i=0;i<t.form.labels.size();i++)if(t.form.labels.get(i).startsWith(name+" ·"))return i;
        throw new AssertionError("missing "+name+" from "+t.form.labels);
    }
    static void panel()throws Exception{
        var t=new PlaylistCreation158();
        try{
            seed(t,"private","通勤","local");
            seed(t,"import","导入","wy");
            seed(t,"second","推荐","local");
            reset();t.turn("把刚刚推荐的歌曲新建歌单，名叫测试");
            t.check(t.form!=null&&t.form.labels.get(0).equals("重新推荐 5 首，只看结果"),"missing source");
            t.choose(0);
            t.check(t.answer.contains("5. **V**")&&t.env.recommendations==1,"five after real clarification");
            t.env.discoveries.clear();
            AgentContinuation178.response(false,"list","list_playlists","{}");
            for(int i=0;i<5;i++)PlaylistCreation158.noCall();
            t.turn("加入歌单");
            System.out.println("180 after recommendation chip: "+t.tools+" "+t.status+" "+t.answer);
            int selected=row(t,"通勤");
            t.check(!t.form.labels.toString().contains("导入")&&t.tools.isEmpty()&&t.env.playlistWrites==0&&bodies.isEmpty(),"unbound target must stay local");
            var consumed=t.form;t.choose(selected);
            t.check(!t.runtime.ownsChoice(consumed)&&t.tools.equals(ADD)&&"completed".equals(t.status)
                    &&keys(t.fetch("private")).equals(List.of("X","Y","Z","W","V","old"))
                    &&keys(t.fetch("second")).equals(List.of("old"))&&t.env.playlistWrites==1,"wrong destination or order");
            t.turn("加入歌单");t.choose(row(t,"通勤"));
            t.check(t.env.playlistWrites==1&&t.env.creates==0&&t.env.recommendations==1&&bodies.isEmpty(),"duplicate or rediscovery");
        }finally{t.runtime.shutdown();}
    }
    static void history(boolean deep)throws Exception{
        var t=new PlaylistCreation158();
        try{
            if(deep)t.config.selected=new AgentConfigStore.Provider(true,"https://api.deepseek.com","deepseek-flash","mock-key");
            reset();seed(t,"target","推荐","local");seed(t,"alt","第二个","local");
            AgentContinuation178.response(deep,"history",AgentTask.RECENT,"{}");
            AgentContinuation178.response(deep,"profile",AgentTask.PROFILE,"{}");
            AgentContinuation178.response(deep,"one",AgentTask.REC,"{\"mode\":\"private\",\"limit\":1}");
            AgentContinuation178.response(deep,"two",AgentTask.REC,"{\"mode\":\"private\",\"limit\":2}");
            t.turn("根据最近常听的歌曲推荐两首新歌");
            t.check(t.tools.equals(List.of(AgentTask.RECENT,AgentTask.PROFILE,AgentTask.REC,AgentTask.REC))
                    &&t.answer.contains("1. **X**")&&t.answer.contains("2. **Y**"),"phone history / profile / two radars");
            t.env.discoveries.clear();
            reset();AgentContinuation178.response(deep,"bad",AgentSemanticPlan.NAME,"{\"action\":\"playlist_pick\",\"positions\":[9]}");
            t.turn(NAMED);
            System.out.println("180 named: "+t.tools+" "+t.status+" "+t.answer);
            boolean direct=t.tools.equals(ADD)&&t.form==null&&bodies.isEmpty()&&keys(t.fetch("target")).equals(List.of("X","Y","old"));
            t.turn(RETRY);
            System.out.println("180 retry: "+t.tools+" "+t.status+" "+t.answer);
            t.check(direct,"duplicate verb failed direct transfer");
            t.choose(row(t,"第二个"));
            t.check(keys(t.fetch("alt")).equals(List.of("X","Y","old"))&&t.env.recommendations==2
                    &&bodies.isEmpty()&&t.env.searchCalls==0&&t.env.creates==0,"second transfer changed recommendation");
        }finally{t.runtime.shutdown();}
    }
    static void varied()throws Exception{
        var forms=List.of("加入歌单","放进歌单","添加到歌单","帮我把这些歌都放进我的歌单","把推荐的加入歌单",
                "把这几首歌都加入到歌单里","加进歌单");
        int i=0;
        for(int n:new int[]{1,2,3,5,8,12,20}){
            var t=new PlaylistCreation158();
            try{
                reset();var ids=new ArrayList<String>();
                for(int j=0;j<n;j++)ids.add("run"+n+"-"+j);
                Collections.shuffle(ids,new Random(n*107L));
                t.env.discoveries.clear();
                for(String id:ids)t.env.discoveries.add(FakeMusicEnv.song(id));
                seed(t,"solo","路上 "+n,"local");
                t.turn("推荐"+n+"首歌");
                t.check(t.answer.contains(n+". **"+ids.get(n-1)+"**"),"visible count "+n);
                t.env.discoveries.clear();t.turn(forms.get(i++));
                t.check(t.form!=null&&t.env.playlistWrites==0&&t.form.labels.size()==1,"must ask even with one playlist "+n);
                t.choose(row(t,"路上 "+n));ids.add("old");
                t.check(keys(t.fetch("solo")).equals(ids)&&t.env.playlistWrites==1,"stored order "+n);
                seed(t,"a","路上"+n,"local");
                t.turn("把这些加入 路上 "+n+" 歌单");
                t.check(t.form==null&&"completed".equals(t.status)&&keys(t.fetch("a")).equals(List.of("old"))
                        &&t.env.playlistWrites==1&&bodies.isEmpty(),"spaces merged two playlists "+n);
            }finally{t.runtime.shutdown();}
        }
    }
    static void rejected()throws Exception{
        var t=new PlaylistCreation158();
        try{
            reset();seed(t,"local","夏日","local");t.turn("给我两首歌");
            AgentContinuation178.response(false,"bad",AgentSemanticPlan.NAME,"{\"action\":\"playlist_pick\",\"positions\":[9]}");
            t.turn("把这几首收录到我那个常用的歌单里面");
            t.check(t.answer.contains("选曲方案与原列表或请求不符")&&t.env.playlistWrites==0,"rejected proposal");
            t.turn(RETRY);t.choose(row(t,"夏日"));
            t.check(keys(t.fetch("local")).equals(List.of("X","Y","old"))&&t.env.recommendations==1,"lost source on rejection");
        }finally{t.runtime.shutdown();}
    }
    static void guards()throws Exception{
        var t=new PlaylistCreation158();
        try{
            for(String phrase:List.of("把刚刚推荐的加入歌单","把你刚推荐给我的都放进歌单","这两首加入加入歌单",
                    "帮我把刚才那几首加到歌单里","刚才推荐的加入歌单")){
                var route=AgentResultPlaylist.parse(phrase);
                t.check(route!=null&&route.existing()&&route.name().isEmpty(),"implicit destination "+phrase);
            }
            for(String phrase:List.of("把刚刚推荐的加入推荐歌单","加到歌单《推荐》","把这几首加入推荐歌单",
                    "加入歌单，名叫 推荐","把这些加到叫推荐的歌单里")){
                var route=AgentResultPlaylist.parse(phrase);
                t.check(route!=null&&route.existing()&&route.name().equals("推荐"),"named destination "+phrase);
            }
            for(String phrase:List.of("新建一个歌单叫旅途然后把这两首歌放进去","把刚刚推荐的做成歌单，叫做旅途",
                    "新建一个歌单，名叫旅途，然后再加进去")){
                var route=AgentResultPlaylist.parse(phrase);
                t.check(route!=null&&!route.existing()&&route.name().equals("旅途"),"create then fill "+phrase);
            }
            reset();t.turn("给我两首歌");
            t.turn("加入歌单");
            t.check(t.form!=null&&t.form.labels.get(0).contains("新建")&&t.env.creates==0,"empty library needs create option");
            t.choose(0);t.check(t.tools.equals(AgentContinuation178.WRITE)&&t.env.creates==1,"create and fill");
            t.turn("加入歌单");int ix=row(t,"Agent推荐");t.choose((int[])null);
            t.turn("加入歌单，名叫没有的名字");
            t.check(t.form!=null&&t.form.labels.get(0).contains("没有的名字")&&t.env.creates==1,"silent creation");
            t.turn(RETRY);t.choose(row(t,"Agent推荐"));
            t.check("completed".equals(t.status)&&t.env.creates==1&&t.env.playlistWrites==1,"retry after unknown destination");
            t.turn("加入歌单");ix=row(t,"Agent推荐");
            t.env.store().renamePlaylist(t.env.agentPlaylists().get(0).id,"已改名");t.choose(ix);
            t.check(!"completed".equals(t.status)&&t.env.playlistWrites==1,"stale target");
            seed(t,"dup","已改名","local");
            t.turn("加入歌单《已改名》");t.check(t.form!=null&&t.form.labels.size()==2,"duplicate names need selection");
            t.choose((int[])null);
            t.turn("这三首歌加入歌单");t.check(t.form!=null&&t.env.playlistWrites==1,"never broaden mismatch");
            t.turn(RETRY);t.check(row(t,"已改名")>=0,"retry after count mismatch");
            t.runtime.restoreConversation(new org.json.JSONArray());t.turn("加入歌单");
            t.check(t.form!=null&&t.form.labels.get(0).contains("重新推荐")&&t.env.playlistWrites==1,"session leak");
            for(String bad:List.of("不要加入歌单","怎么加入歌单","加入歌单吗？","把这几首加入歌单后删除原歌单","把队列第三首加入歌单","把这几首加入接下来播放的歌单","把这两首加入歌单，然后播放","如果加入歌单会怎样")){
                var parsed=AgentResultPlaylist.parse(bad);
                t.check(parsed==null||!parsed.existing(),"overbroad "+bad);
            }
        }finally{t.runtime.shutdown();}
    }
    public static void main(String[] args)throws Exception{
        fakeHttps();
        List<Throwable> errors=new ArrayList<>();
        for(int i=0;i<6;i++)try{
            switch(i){case 0->panel();case 1,2->history(i==2);case 3->guards();case 4->rejected();default->varied();}
        }catch(Throwable e){errors.add(e);System.out.println(e.toString());}
        if(!errors.isEmpty())throw new AssertionError("180 failures "+errors.size(),errors.get(0));
        System.out.println("PASS 180 destination panel, direct target, same-session retry, consent, stale and duplicate targets");
    }
}
