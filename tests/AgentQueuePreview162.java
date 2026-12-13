package com.xingyu.music.agent;

import com.xingyu.music.model.Song;
import java.util.*;
import org.json.*;
import static com.xingyu.music.agent.AgentChoiceReplay154.check;

/** Native runtime/registry/journal. Android preferences, catalog and player are fixture ports. */
final class AgentQueuePreview162 {
    static final String REF="把这三首按顺序插在《轨迹》后面，别切歌";
    static final String NAMED="把《X》、《Y》和《Z》按顺序插在《轨迹》后面，别切歌。";
    static Song anchor(String id){return new Song("wy",id,"轨迹",id,"原声","",145000);}
    static AgentChoiceReplay154 scenario(boolean duplicate){
        AgentChoiceReplay154 f=new AgentChoiceReplay154();
        f.env.queue.set(1,anchor("甲"));
        if(duplicate)f.env.queue.set(3,anchor("乙"));
        return f;
    }
    static List<String> queue(AgentChoiceReplay154 f){return f.env.queue.stream().map(x->x.sourceId).toList();}
    static void preview(AgentChoiceReplay154 f,String word){
        check(f.form!=null&&f.form.title.contains("待播预览")&&f.form.queueBefore.contains(word)&&f.form.queueAfter.contains(word)
                &&f.form.multiple&&f.form.labels.size()==3&&"waiting_confirmation".equals(f.status)&&f.env.writes==0,
                "no truthful preview: "+f.status+" "+f.answer+" "+f.events+" "+(f.form==null?"":f.form.title+" "+f.form.queueBefore));
    }
    static void prior()throws Exception{
        AgentChoiceReplay154 f=scenario(true);
        try{
            check(AgentRuntime.nativeQueueChoice(REF),"no-key composer blocked");
            f.turn(REF);check(f.form==null&&f.env.writes==0&&!f.status.equals("completed"),"invented source");
            f.turn("给我 3 首 R&B");check(f.answer.contains("X")&&f.answer.contains("Z"),"read candidates: "+f.answer);
            f.turn(REF);
            check(f.form!=null&&f.form.labels.size()==2&&f.form.labels.get(1).contains("乙")&&f.env.writes==0,"no duplicate anchor picker: "+f.answer);
            f.choose(f.form,1);preview(f,"乙");
            check(f.form.queueBefore.contains("#5 E")&&f.form.firstUpcoming==4&&f.form.queueAfter.contains("#8 E"),"misleading preview");
            AgentRuntime.ChoiceForm submitted=f.form;
            f.choose(submitted,2,0,1);
            check("completed".equals(f.status)&&queue(f).equals(List.of("A","甲","C","乙","Z","X","Y","E"))
                    &&f.env.writes==3&&f.env.playbackChanges==0&&f.env.playing==f.env.queue.get(0)
                    &&f.answer.contains("Z → X → Y"),"order/receipt: "+f.answer+" "+queue(f));
            f.choose(submitted,1,0,2);check(f.env.writes==3&&"rejected".equals(f.status),"reused order");
            f.turn(NAMED);f.choose(f.form,0);check(f.form!=null&&f.form.queueBefore.contains("甲"),"pending preview of existing songs");
            f.choose(f.form,(int[])null);check("cancelled".equals(f.status)&&f.env.writes==3,"cancelled reorder affected existing queue");
            f.turn("把《Y》放到《C》后面");check(f.form==null&&"completed".equals(f.status)&&queue(f).get(3).equals("Y"),"direct path after cancellation");
            System.out.println("PASS 162 rendered results -> duplicate anchor -> inert queue preview -> permutation -> verified order, one-shot, no skip");
        }finally{f.rt.shutdown();}
    }
    static void named()throws Exception{
        AgentChoiceReplay154 f=scenario(false);
        try{
            f.env.queue.set(4,f.env.discoveries.get(2));
            f.turn(NAMED);preview(f,"甲");
            check(f.env.searchCalls==2&&f.form.labels.get(2).contains("原 #5"),"existing row not reused");
            f.choose(f.form,1,0,2);
            check(f.status.equals("completed")&&queue(f).equals(List.of("A","甲","Y","X","Z","C","D"))
                    &&f.env.playbackChanges==0,"wrong named insertion: "+f.answer+" "+queue(f));
            int writes=f.env.writes;
            f.turn("把《Y》插在《轨迹》后面，别切歌");
            check(f.form==null&&f.status.equals("completed")&&f.env.writes==writes,"single unnecessary confirmation or duplicate write: "+f.answer);
            f.turn("把《C》放到《轨迹》后面");
            check(f.form==null&&f.status.equals("completed")&&f.env.writes==writes+1&&queue(f).get(2).equals("C"),"direct path broken");
            System.out.println("PASS 162 exact titles: mixed moving and adding, correct source IDs, single direct, replay does not duplicate");
        }finally{f.rt.shutdown();}
    }
    static void boundary()throws Exception{
        for(String scenario:List.of("cancel","foreign","repeat","incomplete","stale","cursor","race","switched","closed","silent","gone")){
            AgentChoiceReplay154 f=scenario(false);
            try{
                f.turn(NAMED);preview(f,"甲");
                int[] order={2,1,0};
                switch(scenario){
                    case "cancel" -> order=null;
                    case "repeat" -> order=new int[]{0,1,0};
                    case "foreign" -> order=new int[]{0,1,3};
                    case "incomplete" -> order=new int[]{1,0};
                    case "stale" -> Collections.swap(f.env.queue,3,4);
                    case "cursor" -> f.env.playing=f.env.queue.get(1);
                    case "race" -> f.env.onEdit=()->Collections.swap(f.env.queue,1,3);
                    case "switched" -> f.rt.restoreConversation(new JSONArray());
                    case "closed" -> f.env.onEdit=f.rt::invalidateChoices;
                    case "silent" -> f.env.onEdit=()->f.env.playing=f.env.queue.get(2);
                    case "gone" -> f.env.queue.set(1,new Song("wy","replacement","轨迹","甲","原声","",145000));
                }
                f.choose(f.form,order);
                check(!"completed".equals(f.status)&&f.env.writes==0&&f.env.playbackChanges==0,
                        "unsafe "+scenario+": "+f.answer+" "+f.status+" "+queue(f));
            }finally{f.rt.shutdown();}
        }
        AgentChoiceReplay154 f=scenario(false);
        try{
            f.turn("给我 5 首 R&B");
            f.turn(REF);check(f.form!=null&&f.form.labels.size()==5&&f.form.expectedCount==3&&f.form.queueBefore==null,
                    "guessed three of five: "+f.answer);
            f.choose(f.form,4,3,0);preview(f,"甲");
            f.choose(f.form,1,0,2);
            check("completed".equals(f.status)&&queue(f).equals(List.of("A","甲","W","V","X","C","D","E")),"wrong subset");
        }finally{f.rt.shutdown();}
        check(AgentModelClient.requests.isEmpty(),"unnecessary provider POST");
        System.out.println("PASS 162 forged/partial/replayed/superseded/cancelled orders, playhead & queue races and three-of-five disambiguation, zero provider POST");
    }
    static void artists()throws Exception{
        for(String verb:List.of("插入","移动到")){
            AgentChoiceReplay154 f=scenario(true);
            try{
                f.turn("把《E》"+verb+"不存在的《轨迹》后面，别切歌");
                check(f.form==null&&f.env.writes==0&&!"completed".equals(f.status),"lost explicit artist: "+verb+" "+f.answer);
                f.turn("把《E》"+verb+"甲的《轨迹》后面，别切歌");
                check("completed".equals(f.status)&&f.form==null&&queue(f).equals(List.of("A","甲","E","C","乙")),
                      "wrong artist occurrence: "+verb+" "+f.answer+" "+queue(f));
            }finally{f.rt.shutdown();}
        }
        System.out.println("PASS 162 qualified artist anchors never silently fall back to another recording");
    }
    public static void main(String[] args)throws Exception{prior();named();boundary();artists();}
}
