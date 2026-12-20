package com.xingyu.music.agent;
import org.json.JSONArray;
import org.json.JSONObject;

public class Results171 {
    static void check(boolean value,String prompt){if(!value)throw new AssertionError(prompt);}
    public static void main(String[] args)throws Exception{
        JSONArray rows=new JSONArray();
        for(int i=1;i<=5;i++)rows.put(new JSONObject().put("key","k"+i).put("song_ref","s"+i));
        AgentSelection.Display list=new AgentSelection.Display(AgentSelection.Source.RESULTS,rows);
        for(String q:new String[]{"把这五首加入接下来播放的歌单","加入接下来播放","这5首都加到下一首",
                "把刚才推荐的五首歌加入待播队列","把这几首放到接下来播放","将它们添加到播放队列",
                "把上面这五首按顺序加入接下来播放","帮我把这些歌加到队尾","把前两首加到下一首","把刚推荐的第３首加入接下来播放"}){
            AgentTask task=new AgentTask(q,list,false);
            AgentSelection s=task.selection;
            check(AgentRuntime.nativeQueueChoice(q)&&s!=null&&s.op==AgentSelection.Operation.PLACE&&s.bind(rows).isEmpty(),q);
            check(task.required.equals(java.util.Set.of("queue",AgentTask.QUEUE_VIEW)),q+task.required);
            check(s.keys().length()==(q.contains("前两")?2:q.contains("第")?1:5),q);
            check(s.keys().getString(0).equals(q.contains("第")?"k3":"k1"),q);
            check(AgentSelection.parse(q,null).op==AgentSelection.Operation.ASK,q);
            if(q.contains("接下来"))check(AgentQueuePlacement.interpret(q,java.util.List.of()).kind==AgentQueuePlacement.Kind.NEXT,q);
        }
        for(String q:new String[]{"把这六首加入接下来播放","别把这五首加入接下来播放","怎么把这五首加入接下来播放？",
                "把这五首加入《接下来播放》歌单","把这五首加入接下来播放并删除歌单","加入播放队列","把这五首加入接下来播放吗"}){
            AgentSelection s=AgentSelection.parse(q,list);
            check(s==null||s.op!=AgentSelection.Operation.PLACE||!s.bind(rows).isEmpty(),q);
        }
        for(String q:new String[]{"按我最近口味找 5 首 R&B，加入接下来播放。","给我三首爵士乐，然后放到下一首"}){
            AgentTask task=new AgentTask(q,null,false);
            check(task.selection!=null&&task.selection.op==AgentSelection.Operation.PLACE&&task.hasWrites()
                  &&task.required.contains(AgentTask.DISCOVER)&&AgentRuntime.nativeQueueChoice(q),q);
        }
        for(String q:new String[]{"给我5首R&B，不要加入接下来播放","给我5首R&B，别加入队列，然后加入接下来播放",
                "如果给我5首R&B，加入接下来播放？","搜索《晴天》并加入接下来播放","给我21首爵士，加入接下来播放"}){
            AgentSelection pick=AgentSelection.parse(q,list);
            check(pick==null||pick.op!=AgentSelection.Operation.PLACE,q);
        }
        System.out.println("PASS 171 native scope, order, quantities and refusal");
    }
}
