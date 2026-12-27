package com.xingyu.music.agent;

import java.util.List;
import org.json.*;
import static com.xingyu.music.agent.AgentNativeWire157.*;
import static com.xingyu.music.agent.PlaylistCreation158.keys;

/** Real runtime, task graph, registry, wire decoder and LibraryStore. Scripted transport and device. */
final class AgentContinuation178 {
    static final String SCREEN="把你上面的这几首新建一个歌单，叫做Agent推荐，然后把这几首歌放进去";
    static final List<String> WRITE=List.of("create_playlist","add_songs_to_playlist","get_playlist");
    static void response(boolean deep,String id,String name,String args){
        JSONObject call=fn(id,name,args);
        if(deep)sse(event(message(call.put("index",0)),"tool_calls")+DONE);
        else json(envelope(message(call),"tool_calls"));
    }
    static void multi(boolean deep)throws Exception{
        var t=new PlaylistCreation158();
        try{
            if(deep)t.config.selected=new AgentConfigStore.Provider(true,"https://api.deepseek.com","deepseek-flash","mock-key");
            reset();
            response(deep,"hist",AgentTask.RECENT,"{}");
            response(deep,"rec",AgentTask.REC,"{\"mode\":\"private\",\"limit\":5}");
            json(envelope(text("1. 一首并不存在的歌"),"stop"));
            t.turn("根据我最近常听的歌推荐五首新歌");
            t.check(t.tools.equals(List.of(AgentTask.RECENT,AgentTask.REC))&&"completed".equals(t.status),"history + discovery");
            t.check(t.answer.contains("1. **X**")&&t.answer.contains("5. **V**")&&!t.answer.contains("不存在"),
                    "visible list must be the verified rows, not a model summary");
            t.check(bodies.size()==2,"unnecessary summary request");
            reset();t.env.discoveries.clear();
            t.turn(SCREEN);
            t.check("completed".equals(t.status)&&t.tools.equals(WRITE)&&bodies.isEmpty(),"screenshot continuation");
            var p=t.env.agentPlaylists().get(0);
            t.check(p.name.equals("Agent推荐")&&keys(p).equals(List.of("X","Y","Z","W","V")),"wrong name or order");
            t.check(t.env.recommendations==1&&t.env.searchCalls==0&&t.env.playbackChanges+t.env.writes==0,"re-discovery or playback");
            t.check(t.receipts.stream().allMatch(r->r.optBoolean("verified")&&p.id.equals(r.getJSONObject("playlist").getString("playlist_id"))),"identity");
            System.out.println("PASS 178 "+(deep?"DeepSeek SSE":"Agnes JSON")+" history → verified list → "+t.tools+" without a follow-up POST");
        }finally{t.runtime.shutdown();}
    }
    static void guarded()throws Exception{
        var t=new PlaylistCreation158();
        try{
            reset();t.turn(SCREEN);
            t.check(t.form!=null&&t.tools.isEmpty()&&t.env.creates==0,"missing source must clarify before any operation");
            t.choose((int[])null);
            t.turn("给我 5 首 R&B");
            t.turn("把刚才推荐的第4首和第2首放进新建的歌单《周末 推荐》");
            var p=t.env.agentPlaylists().get(0);
            t.check(p.name.equals("周末 推荐")&&keys(p).equals(List.of("W","Y")),"explicit order");
            t.turn("给我 5 首 R&B");
            t.turn("新建一个叫《周末 推荐》的歌单，把上面这些歌都加进去");
            t.check(t.form!=null&&t.env.creates==1&&t.env.playlistWrites==1,"same-name list silently edited");
            t.choose(0);
            t.check("completed".equals(t.status)&&t.env.creates==1&&t.env.playlistWrites==2&&
                    keys(t.fetch(p.id)).equals(List.of("X","Z","V","W","Y")),"approved existing list did not reconcile");
            t.turn("给我 5 首 R&B");t.turn("把上面的这六首歌新建一个歌单，叫做测试");
            t.check(t.form!=null&&t.env.creates==1&&t.env.playlistWrites==2,"count mismatch broadened");
            t.choose((int[])null);
            t.turn("给我 5 首 R&B");t.runtime.restoreConversation(new JSONArray());
            t.turn(SCREEN);t.check(t.form!=null&&t.env.creates==1,"stale session");
            t.choose((int[])null);
            t.turn("给我 5 首 R&B");t.env.loseAck=true;t.turn(SCREEN);
            t.check(t.tools.equals(WRITE)&&"completed".equals(t.status)&&t.env.playlistWrites==3,"lost ACK duplicated write");
            System.out.println("PASS 178 missing source, order, conflict, count, session isolation and lost acknowledgement");
        }finally{t.runtime.shutdown();}
    }
    static void clarification()throws Exception{
        var t=new PlaylistCreation158();
        try{
            reset();t.turn(SCREEN);
            var stale=t.form;
            t.choose(0);
            t.check("completed".equals(t.status)&&t.env.recommendations==1&&t.env.creates==0,"clarification replayed a write");
            t.turn("把这几首安排一下");
            t.check(t.form!=null&&t.form.labels.size()>=3&&t.tools.isEmpty(),"ambiguous follow-up did not ask");
            t.check(!t.runtime.ownsChoice(stale),"previous choice still live");
            t.choose(0);
            t.check(t.env.creates==0&&t.env.writes==0&&t.env.playbackChanges==0&&t.env.playlistWrites==0,
                    "clarification directly changed library");
            t.turn("把这几首安排一下");
            t.choose(1);
            t.check(t.form!=null&&t.env.writes==0&&t.form.title.contains("接下来播放"),"preview must wait for permission");
            t.choose(0);
            t.check(t.tools.equals(List.of("get_play_queue","add_to_queue"))&&t.env.playbackChanges==0&&
                    t.env.queue.subList(1,6).equals(t.env.discoveries)&&"completed".equals(t.status),"approved next set");
            t.turn("给我 5 首 R&B");
            t.turn("把这几首安排一下");
            t.choose((int[])null);
            t.turn("把你刚才推荐的这几首歌放到新建的叫“agent推荐”的歌单里");
            t.check("completed".equals(t.status)&&t.tools.equals(WRITE)&&bodies.isEmpty(),"paraphrase");
            for(String q:List.of("不要"+SCREEN,"如果"+SCREEN+"会怎样？","怎么"+SCREEN,"我没让你"+SCREEN,
                    "请解释“"+SCREEN+"”","把上面这些歌新建一个歌单，叫做A，然后删掉旧歌单","把这几首加到播放队列",
                    "把新歌放进新建歌单《另一个》","把上面这些歌放到新建歌单《主题》，再去搜新歌")){
                AgentTask task=new AgentTask(q);
                t.check(task.draft==null||!task.draft.fromResults()||task.draft.name.isEmpty(),"overbroad transfer "+q);
            }
            System.out.println("PASS 178 clarification is read-only, cancellable and single-use");
        }finally{t.runtime.shutdown();}
    }
    static void variants()throws Exception{
        for(String prompt:List.of("把新推的歌放到一个新建的叫“agent推荐”的歌单",
                "新建歌单《agent推荐》，把刚刚推荐的歌都加进去",
                "把上面几首歌做成一个歌单，名字叫agent推荐",
                "用你刚才推荐的歌曲建个名为「agent推荐」的歌单")){
            var t=new PlaylistCreation158();
            try{
                reset();t.turn("给我 5 首 R&B");t.turn(prompt);
                t.check("completed".equals(t.status)&&t.tools.equals(WRITE)&&bodies.isEmpty()&&
                        "agent推荐".equals(t.env.agentPlaylists().get(0).name),"unbound paraphrase "+prompt);
            }finally{t.runtime.shutdown();}
        }
        var t=new PlaylistCreation158();
        try{
            reset();t.turn("给我 5 首 R&B");
            t.turn("把这些歌放到歌单《没有这个目标》");
            t.check(t.form!=null&&t.env.creates==0&&t.env.playlistWrites==0,"existing-only target created");
            t.choose((int[])null);
            t.turn("把上面的这几首新建一个歌单，叫做推荐，然后从里面挑两首放进去");
            t.check(t.form!=null&&t.env.creates==0&&t.env.playlistWrites==0,"partial request widened");
            t.choose((int[])null);
            t.turn(SCREEN);t.turn(SCREEN);t.choose(0);
            t.check("completed".equals(t.status)&&t.env.creates==1&&t.env.playlistWrites==1,"repeated membership");
            t.turn(SCREEN);
            t.env.store().renamePlaylist(t.env.agentPlaylists().get(0).id,"换名");
            t.choose(0);
            t.check(!"completed".equals(t.status)&&t.env.creates==1&&t.env.playlistWrites==1,"destination race");
            System.out.println("PASS 178 paraphrases, limited scope, idempotence, stale destination");
        }finally{t.runtime.shutdown();}
    }
    static void seeds()throws Exception{
        var task=new AgentTask("根据最近常听给我推荐三首新歌");
        task.record(AgentTask.RECENT,new JSONObject(),new JSONObject().put("success",true).put("verified",true),false);
        for(String batch:List.of("XY","YZ")){
            JSONArray rows=new JSONArray();
            for(String s:batch.split(""))rows.put(new JSONObject().put("key",s).put("song_ref","ref_"+s).put("title",s));
            task.record("find_similar_songs",new JSONObject(),new JSONObject().put("success",true).put("verified",true).put("tracks",rows),false);
        }
        expect(task.complete()&&task.displayed.rows.length()==3&&task.displayed.rows.getJSONObject(0).getString("key").equals("X")
                &&task.displayed.rows.getJSONObject(2).getString("key").equals("Z"),"merged stable seed order");
        var t=new PlaylistCreation158();
        try{
            reset();
            json(envelope(text("{}"),"stop"));
            json(envelope(message(fn("h",AgentTask.RECENT,"{}"),fn("p",AgentTask.PROFILE,"{}")),"tool_calls"));
            response(false,"r",AgentTask.REC,"{\"mode\":\"private\",\"limit\":5}");
            t.turn("分析我最近常听的歌，推荐五首新歌");
            t.check(t.answer.contains("画像")&&t.answer.contains("5. **V**"),"profile evidence lost to catalog");
            reset();t.turn(SCREEN);
            t.check(t.tools.equals(WRITE)&&bodies.isEmpty(),"analysis → list → create");
        }finally{t.runtime.shutdown();}
    }
    static final String TWELVE="把这些新建歌单，名叫推荐";
    static final String THREE="把你上面的这三首新建一个歌单，叫做Agent推荐";
    static void examples179()throws Exception{
        var first=new PlaylistCreation158();
        var second=new PlaylistCreation158();
        try{
            reset();
            var expected=new java.util.ArrayList<String>();
            first.env.discoveries.clear();
            for(int i=1;i<=12;i++){
                expected.add("track"+i);
                first.env.discoveries.add(FakeMusicEnv.song("track"+i));
            }
            first.turn("推荐十二首歌");
            first.check(first.answer.contains("12. **track12**"),"12 visible rows");
            for(int i=0;i<6;i++)PlaylistCreation158.noCall();
            first.turn(TWELVE);
            boolean twelve=first.tools.equals(WRITE)&&"completed".equals(first.status)&&bodies.isEmpty()
                    &&first.env.recommendations==1&&first.env.agentPlaylists().get(0).name.equals("推荐")
                    &&keys(first.env.agentPlaylists().get(0)).equals(expected);
            System.out.println("179 12 rows: "+first.tools+" "+first.status+" "+first.answer);
            reset();
            second.turn("推荐一首歌");
            second.check(second.answer.contains("1. **X**"),"first recommendation");
            second.env.discoveries.clear();second.turn("再推两首");
            second.check(!second.status.equals("completed"),"empty batch");
            second.env.discoveries.addAll(List.of(FakeMusicEnv.song("Y"),FakeMusicEnv.song("Z")));
            second.turn("再推两首");
            second.check(second.answer.contains("2. **Z**"),"second batch");
            second.turn(THREE);
            System.out.println("179 1 + empty + 2: "+second.tools+" "+second.status+" "+second.answer);
            second.check(second.tools.equals(WRITE)&&"completed".equals(second.status)&&bodies.isEmpty()
                    &&keys(second.env.agentPlaylists().get(0)).equals(List.of("X","Y","Z"))
                    &&second.env.agentPlaylists().get(0).name.equals("Agent推荐"),"continuation over empty batch");
            first.check(twelve,"名叫推荐 is an opaque title");
        }finally{first.runtime.shutdown();second.runtime.shutdown();}
    }
    static void boundaries179()throws Exception{
        for(String q:List.of("把刚刚推荐给我的歌曲新建一个歌单，名叫推荐","把这些建个歌单取名为推荐",
                "把你刚才推荐的歌放到新建的叫推荐的歌单里","把这些做成歌单，名称叫做推荐",
                "把它刚刚推荐给我的歌曲新建一个歌单，名叫推荐，把刚刚推荐的歌曲添加进去")){
            var r=AgentResultPlaylist.parse(q);
            expect(r!=null&&r.name().equals("推荐")&&!r.existing(),"name and reference "+q);
        }
        var t=new PlaylistCreation158();
        try{
            reset();t.turn("推荐一首歌");t.turn("再推两首");
            t.check(t.answer.contains("1. **Y**")&&t.answer.contains("2. **Z**"),"do not recommend X again");
            t.turn("把这些新建歌单，名叫推荐");
            t.check(keys(t.env.agentPlaylists().get(0)).equals(List.of("Y","Z")),"unqualified these is latest batch");
            t.turn("推荐一首歌");t.turn("推荐两首歌");t.turn(THREE);
            t.check(t.form!=null&&t.env.creates==1,"unrelated requests cannot be combined");
            t.choose((int[])null);
            t.turn("推荐两首歌");t.turn("再推两首");t.turn(THREE);
            t.check(t.form!=null&&t.env.creates==1,"cannot cut older batch in half");
            t.choose((int[])null);
            t.turn("推荐一首歌");t.turn("再推两首");t.runtime.restoreConversation(new JSONArray());t.turn(THREE);
            t.check(t.form!=null&&t.env.creates==1,"session must not leak a merged set");
            t.choose((int[])null);
            t.turn("推荐一首歌");t.turn("再推两首");t.turn("再推一首");
            t.turn("把上面这四首新建一个歌单，叫做合集");
            t.check(t.tools.equals(WRITE)&&keys(t.env.agentPlaylists().stream().filter(p->p.name.equals("合集")).findFirst().orElseThrow())
                    .equals(List.of("X","Y","Z","W")),"three batches");
            t.turn("推荐两首歌");t.turn("把刚刚推荐给我的歌曲新建一个歌单，把刚刚推荐的歌曲添加进去");
            t.check(t.form!=null&&t.form.labels.get(0).contains("Agent推荐")&&t.env.creates==2,"missing name must preview");
            t.choose(0);
            t.check(t.env.creates==3&&t.status.equals("completed")&&bodies.isEmpty(),"approved default name");
            System.out.println("PASS 179 context boundaries, duplicate filtering, proposal, three batches");
        }finally{t.runtime.shutdown();}
        var catalog=new PlaylistCreation158();
        try{
            reset();
            response(false,"history",AgentTask.RECENT,"{}");
            response(false,"first",AgentTask.REC,"{\"mode\":\"private\",\"limit\":1}");
            catalog.turn("根据最近常听推荐一首新歌");
            catalog.check(catalog.answer.contains("1. **X**")&&bodies.size()==2,"first turn via model catalog");
            reset();catalog.turn("再推两首");catalog.turn(THREE);
            catalog.check(catalog.tools.equals(WRITE)&&bodies.isEmpty()&&
                    keys(catalog.env.agentPlaylists().get(0)).equals(List.of("X","Y","Z")),"model catalog → native continuation");
        }finally{catalog.runtime.shutdown();}
    }
    public static void main(String[] args)throws Exception{
        fakeHttps();
        examples179();
        boundaries179();
        AgentTask before=new AgentTask(SCREEN);
        System.out.println("178 screenshot plan without context: "+before.required);
        multi(false);multi(true);guarded();clarification();variants();seeds();
    }
}
