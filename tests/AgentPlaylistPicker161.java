package com.xingyu.music.agent;

import java.util.List;
import org.json.JSONObject;
import static com.xingyu.music.agent.AgentNativeWire157.*;
import static com.xingyu.music.agent.PlaylistCreation158.*;

/** Replays the device's composer text. Scripted HTTPS responses are not a provider transcript. */
final class AgentPlaylistPicker161 {
    static final String ASK="推荐几首适合夜晚听的 R&B，让我点选。选完后，把选中的歌加到「夜晚 R&B」歌单。如果已有同名歌单，就用已有的，不要重复创建，也不要播放。";
    static void recordedShape(){
        reset();
        json(envelope(message(fn("r1",AgentTask.REC,"{\"mode\":\"private\",\"style\":\"R&B\"}"),
                fn("list","list_playlists","{}")),"tool_calls"));
        json(envelope(message(fn("r2",AgentTask.REC,"{\"mode\":\"private\",\"style\":\"夜晚 R&B\"}"),
                fn("s1",AgentTask.LOOKUP,"{\"query\":\"R&B\"}"),
                fn("s2",AgentTask.LOOKUP,"{\"query\":\"夜晚 R&B\"}"),
                fn("profile",AgentTask.PROFILE,"{}")),"tool_calls"));
        for(int i=0;i<3;i++)json(envelope(text("没有找到歌曲。"),"stop"));
    }
    public static void main(String[] args)throws Exception{
        fakeHttps();
        PlaylistCreation158 t=new PlaylistCreation158();
        try{
            t.seed("mine","A"); t.env.category=new AgentEnvironment.CategoryTracks("R&B/Soul","42",List.copyOf(t.env.discoveries));
            t.env.discoveries.clear();
            recordedShape();
            t.turn(AgentFollowUpAuthorization.contextualRequest(ASK,"上一条不是操作建议"));
            AgentTask goal=new AgentTask(ASK);
            System.out.println("V161 prompt replay: required="+goal.required+" draft="+(goal.draft!=null)
                +" selection="+(goal.selection!=null)+" POST="+bodies.size()+" tools="+t.tools+" form="+(t.form!=null)+" outcome="+t.status+" "+t.answer);
            t.check(t.form!=null&&t.form.multiple,"expected chooser when category provides candidates");
            t.choose(2,0);
            t.check("completed".equals(t.status)&&t.env.playlistWrites==1&&t.env.creates==0&&keys(t.fetch("mine")).equals(List.of("Z","X","A")),"write");
            System.out.println("PASS 161: "+t.tools+" "+t.answer);
        } finally {t.runtime.shutdown();}
    }
}
