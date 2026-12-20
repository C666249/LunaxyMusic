package com.xingyu.music.agent;

import static com.xingyu.music.agent.AgentNativeWire157.*;
import com.xingyu.music.model.Song;
import java.util.List;

final class NamedQueueMove171 {
    static final String REPORTED="云影放回月光前面吧，别切到那首。弄完再把停播倒计时改成二十分钟。";
    static Song song(String id,String title){return new Song("wy",id,title,"本地样本","样本","",90000);}
    static AgentNativeWire157 fixture(){
        reset();
        AgentNativeWire157 f=new AgentNativeWire157();
        f.env.queue.clear();
        f.env.queue.addAll(List.of(song("now","早风"),song("mark","月光"),song("other","银河"),song("from","云影")));
        f.env.playing=f.env.queue.get(0);
        return f;
    }
    static List<String> order(AgentNativeWire157 f){return f.env.queue.stream().map(s->s.title).toList();}
    static void request(String text,java.util.function.Consumer<AgentNativeWire157> setup,List<String> after,long minutes,
                        boolean completed,boolean attempted)throws Exception{
        AgentNativeWire157 f=fixture();
        try{
            setup.accept(f);
            Song playing=f.env.playing;
            f.turn(text);
            expect(after.equals(order(f)), "order: "+order(f)+" "+f.status+" "+f.answer);
            expect(f.env.playing==playing&&f.env.playbackChanges==0&&f.env.searchCalls==0
                    &&f.env.playlistWrites==0&&f.env.favoriteWrites==0,"unexpected side effect");
            expect(f.env.timer==minutes*60000L,"bad timer: "+f.env.timer+" "+f.tools+" "+f.answer);
            expect(completed=="completed".equals(f.status),"bad state "+f.status+" "+f.answer);
            expect(bodies.isEmpty(),"unexpected model call "+bodies.size());
            expect(f.env.writes==(attempted?1:0),"unexpected writes "+f.env.writes);
            if(minutes>0)expect(f.tools.equals(List.of("get_play_queue","add_to_queue","set_sleep_timer")),
                    "timer dependency/out-of-scope tool "+f.tools);
            else expect(!f.tools.contains("set_sleep_timer"),"timer dispatched before verified move");
        }finally{f.runtime.shutdown();}
    }
    public static void main(String[] args)throws Exception{
        fakeHttps();
        List<String> initial=List.of("早风","月光","银河","云影");
        request(REPORTED,f->{},List.of("早风","云影","月光","银河"),20,true,true);
        request("把《月光》挪到《云影》后边，不要播放那首。",f->{},List.of("早风","银河","云影","月光"),0,true,true);
        request(REPORTED,f->f.env.queue.add(song("second","月光")),List.of("早风","月光","银河","云影","月光"),0,false,false);
        request(REPORTED,f->f.env.playing=f.env.queue.get(3),initial,0,false,false);
        request(REPORTED,f->f.env.ignoreMove=true,initial,0,false,true);
        request("云影放回不存在的歌前面。弄完再把停播倒计时改成二十分钟。",f->{},initial,0,false,false);
        request("云影放回月光前面。完成后再把睡眠定时改为二十分钟或三十分钟。",f->{},initial,0,false,false);
        request("云影放回月光前面。完成后再把睡眠定时改为半个钟。",f->{},initial,0,false,false);
        expect(AgentQueuePlacement.namedMove("云影别放回月光前面")==null,"negative route accepted");
        expect(AgentQueuePlacement.namedMove("云影放回月光前面了吗？")==null,"question routed as write");
        expect(AgentQueuePlacement.namedMove("如果云影移到月光之前会怎样？")==null,"hypothetical routed as write");
        System.out.println("PASS named live queue move + verified timer, before/after, absent or duplicate anchors, current track, failed native write, negation, question and invalid timers");
    }
}
