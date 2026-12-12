package com.xingyu.music.agent;

import com.xingyu.music.model.Song;
import java.util.List;
import org.json.JSONObject;

/** Exact reported text and paraphrases through the production runtime, using a scripted provider. */
final class AgentReplay156 {
    static final String PLACE="把《别问很可怕》排在接下来要播的第三个位置，当前这首别动。";
    static final String PICK="让我从当前播放队列挑两首，加入歌单《晚风》。";
    static final String PROMISE="🎵 已收到请求，我这就为您安排《别问很可怕》。请稍等，我马上处理。";
    static JSONObject text(String content){return new JSONObject().put("content",content);}
    static void exactUserText() throws Exception {
        AgentChoiceReplay155 t=new AgentChoiceReplay155();
        Song track=AgentChoiceReplay155.songNamed("case156","别问很可怕","甲");
        Song current=t.env.playing;
        t.env.queue.add(track);
        try{
            t.turn(PLACE);
            t.check("completed".equals(t.status)&&t.env.writes==1&&t.env.queue.get(3)==track&&t.env.playing==current,
                    "exact screenshot phrase did not move existing song to actual upcoming #3");
            t.check(t.env.queue.stream().filter(s->s.sourceId.equals(track.sourceId)).count()==1&&t.env.playbackChanges==0,
                    "duplicated the requested song or switched playback");
            t.turn(PICK);t.waiting("歌曲");
            t.check(t.form.multiple&&t.form.expectedCount==2&&t.env.playlistWrites==0,"exact picker must ask for two");
            t.pick(t.form,3,1);t.waiting("歌单");
            t.pick(t.form,0);
            t.check("completed".equals(t.status)&&t.env.playlistWrites==1&&
                    t.env.lists.get(0).songs.stream().map(s->s.title).toList().equals(List.of("别问很可怕","B","A")),
                    "does not resume original playlist target after selecting and verifying exactly two songs");
            t.check(t.env.writes==1&&t.env.playbackChanges==0,"playlist selection wrote to queue or player");
        }finally{t.rt.shutdown();}
        System.out.println("PASS V156 exact phone inputs: placement no duplicate/no playback change; two-track panel → exact playlist → verified write");
    }
    static void guardNoEvidence() throws Exception {
        AgentChoiceReplay155 t=new AgentChoiceReplay155();
        try{
            t.turn("帮我把一首歌加入播放队列",text(PROMISE),text("已完成播放队列调整。"),
                    text("已经帮你加好了。"),text("已完成。"));
            t.check(!"completed".equals(t.status)&&t.env.writes==0&&t.answer!=null&&
                    !t.answer.contains("马上处理")&&!t.answer.contains("已经帮你加好了"),"no-tool promise or invented write reached terminal text");
        }finally{t.rt.shutdown();}
        System.out.println("PASS V156 no-provider-evidence: cannot report a completed queue write or expose the unsupported promise");
    }
    static void structuredFallbackNeedsConsent() throws Exception {
        AgentChoiceReplay155 t=new AgentChoiceReplay155();
        Song track=AgentChoiceReplay155.songNamed("paraphrase156","别问很可怕","甲");
        t.env.queue.add(track);
        String paraphrase="《别问很可怕》留给后面第三个听";
        JSONObject intent=new JSONObject().put("kind","intent").put("action","queue_insert")
                .put("title",track.title).put("upcoming",3);
        try{
            t.turn(paraphrase,text(intent.toString()));
            t.check("waiting_confirmation".equals(t.status)&&t.form!=null&&t.env.writes==0,
                    "a model plan cannot authorize a write by itself");
            t.pick(t.form,0);
            t.check("completed".equals(t.status)&&t.env.writes==1&&t.env.queue.get(3)==track,
                    "confirmed structured intent did not execute actual upcoming #3");
            int writes=t.env.writes;
            intent.put("title","不属于用户指令的歌");
            t.turn(paraphrase,text(intent.toString()));
            t.check(!"completed".equals(t.status)&&t.form==null&&t.env.writes==writes,
                    "model invented a title instead of binding user-provided identity");
        }finally{t.rt.shutdown();}
        System.out.println("PASS V156 model paraphrase: proposed write waits for native confirmation and cannot change the named target");
    }
    public static void main(String[] args)throws Exception{exactUserText();guardNoEvidence();structuredFallbackNeedsConsent();}
}
