package com.xingyu.music.agent;

import java.util.List;
import java.util.concurrent.TimeUnit;
import org.json.JSONArray;
import org.json.JSONObject;
import static com.xingyu.music.agent.AgentNativeWire157.*;
import static com.xingyu.music.agent.PlaylistCreation158.*;

/** Independent utterances: exercise the real composer, HTTP wire decoder and
 * store. Fake HTTPS drives policy tests only; opt-in live mode is loopback only. */
final class AgentPlaylistPlan163 {
    static final String TOOL=AgentPlaylistPlanner.TOOL,REC=AgentTask.REC,GET=AgentPlaylistDraft.GET,
            ADD=AgentPlaylistDraft.ADD,TIMER=AgentTask.TIMER;
    record Intent(String text,String genre,int pool,int picks,int minutes){
        JSONObject args(){
            return new JSONObject().put("selection",pool==0?(picks==0?"数量不限":"我选"+picks+"首"):"你推荐"+pool+"首"+(picks==0?"，我任选":"，我选"+picks+"首")).put("minutes",minutes);
        }
    }
    static final List<Intent> CASES=List.of(
            new Intent(AgentPlaylistTimer162.PHONE,"R&B",0,3,30),
            new Intent("今晚放松下：给我找五首爵士，里面我自己勾两首，收进《夜晚 R&B》这个歌单。半小时后暂停。","jazz",5,2,30),
            new Intent("已有歌单《夜晚 R&B》想添点民谣。先给四首候选，我勾上的才放进去。","folk",4,0,0),
            new Intent("摇滚来一批吧；我要从里面圈三首，塞进歌单「夜晚 R&B」。过二十分钟暂停。","rock",0,3,20),
            new Intent("歌单《夜晚 R&B》只收我选的两首。麻烦先列五首电子乐，四十五分钟后暂停。","electronic",5,2,45),
            new Intent("能给我几首好听的 RnB 做备选，等我选定两首就归入已有歌单《夜晚 R&B》，15 分钟后自动暂停。","R&B",0,2,15),
            new Intent("帮我物色四首 city pop。中意的我勾两首存进歌单《夜晚 R&B》。","city pop",4,2,0),
            new Intent("给歌单《夜晚 R&B》补点音乐吧，推五首 lo-fi 供我筛，挑中的三首添进去，然后设个一小时的睡眠定时。","lo-fi",5,3,60),
            new Intent("我自己从你找的五首节奏布鲁斯里选两首，放进「夜晚 R&B」歌单。别切歌。","R&B",5,2,0),
            new Intent("让已有歌单《夜晚 R&B》添点 R&B，先推五首作备选，我自己勾三首放进去，再定时十五分钟后暂停。","R&B",5,3,15));

    static void reply(String id,JSONObject args){json(envelope(message(fn(id,TOOL,args.toString())),"tool_calls"));}
    static void isolated(JSONObject request,Intent goal,boolean correction){
        JSONArray tools=request.getJSONArray("tools"),messages=request.getJSONArray("messages");
        expect(tools.length()==1&&TOOL.equals(tools.getJSONObject(0).getJSONObject("function").getString("name"))
                &&!tools.toString().contains("song_ref")&&!tools.toString().contains("playlist_id")
                &&!tools.toString().contains("set_sleep_timer")&&!tools.toString().contains("play_music"),"wrong advertised capabilities");
        expect(messages.length()==(correction?4:2)&&goal.text.equals(messages.getJSONObject(1).getString("content"))
                &&!messages.toString().contains("上一轮隐私")&&!messages.toString().contains("private-playlist-id"),"unrelated context");
    }

    static boolean accepted(PlaylistCreation158 t,Intent goal,boolean live)throws Exception{
        t.seed("private-playlist-id","A");
        if(live)t.config.selected=new AgentConfigStore.Provider(false,"https://loopback.invalid/v1","lunaxy-qa-qwen3","loopback-placeholder");
        else reply("plan",goal.args());
        t.runtime.sendCancellable(goal.text,t).get(55,TimeUnit.SECONDS);
        if(live&&(t.form==null||t.form.expectedCount!=goal.picks||t.form.labels.size()!=(goal.pool==0?5:goal.pool))){
            t.check(t.env.playlistWrites==0&&t.env.timerWrites==0&&!"completed".equals(t.status),"no plan still mutated");
            return false;
        }
        if(!live){t.check(bodies.size()==1,"expected planner");isolated(bodies.get(0),goal,false);}
        t.check(t.form!=null&&t.form.multiple&&t.form.title.contains(NAME)&&t.form.expectedCount==goal.picks
                &&goal.genre.equals(t.env.style)&&t.form.labels.size()==(goal.pool==0?5:goal.pool)
                &&t.env.playlistWrites==0&&t.env.timerWrites==0&&t.tools.contains(TOOL)&&t.tools.contains(REC)
                &&t.receipts.get(0).optBoolean("proposal_only")&&!t.receipts.get(0).optBoolean("executed"),"no confirmed picker for "+goal.text);
        int n=goal.picks==0?1:goal.picks;
        int[] order=new int[n];for(int i=0;i<n;i++)order[i]=n-1-i;
        t.choose(order);
        List<String> expected=switch(n){case 1->List.of("X","A");case 2->List.of("Y","X","A");default->List.of("Z","Y","X","A");};
        t.check("completed".equals(t.status)&&t.env.playlistWrites==1&&t.env.timerWrites==(goal.minutes>0?1:0)
                &&t.env.timer==goal.minutes*60000L&&expected.equals(keys(t.fetch("private-playlist-id")))
                &&t.env.creates==0&&t.env.writes==0&&t.env.playbackChanges==0&&t.env.favoriteWrites==0
                &&t.tools.subList(t.tools.lastIndexOf(REC),t.tools.size()).equals(goal.minutes==0?
                   List.of(REC,GET,ADD,GET):List.of(REC,GET,ADD,GET,TIMER)),"wrong business effects");
        return true;
    }
    static int requests;
    static void local(){
        // Transport substitution only in this opt-in JVM test process. No
        // keys or user data; a fixed host and port, no proxy/redirect/egress.
        java.net.URL.setURLStreamHandlerFactory(scheme->!"https".equals(scheme)?null:new java.net.URLStreamHandler(){
            protected java.net.URLConnection openConnection(java.net.URL url)throws java.io.IOException{
                expect("https://loopback.invalid/v1/chat/completions".equals(url.toString()),"unexpected URL");
                requests++;
                return new java.net.HttpURLConnection(url){
                    final java.io.ByteArrayOutputStream buffer=new java.io.ByteArrayOutputStream();
                    byte[] raw;
                    public void connect(){}public void disconnect(){}public boolean usingProxy(){return false;}
                    public java.io.OutputStream getOutputStream(){return buffer;}
                    public int getResponseCode()throws java.io.IOException{
                        java.net.HttpURLConnection local=(java.net.HttpURLConnection)new java.net.URL("http://127.0.0.1:19163/v1/chat/completions").openConnection(java.net.Proxy.NO_PROXY);
                        local.setInstanceFollowRedirects(false);local.setConnectTimeout(1000);local.setReadTimeout(20000);
                        local.setDoOutput(true);local.setRequestProperty("Content-Type","application/json");
                        try(var out=local.getOutputStream()){out.write(buffer.toByteArray());}
                        try{
                            int status=local.getResponseCode();
                            if(status==200){
                                try(var input=local.getInputStream()){raw=input.readNBytes(2097152);}
                                JSONArray calls=new JSONObject(new String(raw,java.nio.charset.StandardCharsets.UTF_8))
                                        .getJSONArray("choices").getJSONObject(0).getJSONObject("message").optJSONArray("tool_calls");
                                if(calls!=null&&calls.length()==1)
                                    System.out.println("PROPOSED: "+calls.getJSONObject(0).getJSONObject("function").optString("arguments"));
                            }
                            return status;
                        }finally{local.disconnect();}
                    }
                    public String getContentType(){return "application/json";}
                    public java.io.InputStream getInputStream(){return new java.io.ByteArrayInputStream(raw);}
                };
            }
        });
    }
    public static void main(String[] args)throws Exception{
        boolean live=args.length==1&&args[0].equals("--loopback");
        if(live)local();else fakeHttps();
        int passed=0;
        for(Intent goal:CASES){
            reset();var t=new PlaylistCreation158();
            try{
                int start=requests;
                boolean ok=accepted(t,goal,live);if(ok)passed++;
                System.out.println((ok?"PASS":"INCOMPLETE")+" "+goal.text+" calls="+(live?requests-start:bodies.size())
                        +" tools="+t.tools+" status="+t.status+" writes="+t.env.playlistWrites+" timer="+t.env.timer);
            }finally{t.runtime.shutdown();}
        }
        System.out.println((live?"LIVE":"FIXTURE")+" PLAYLIST PROPOSAL: "+passed+"/"+CASES.size());
        expect(passed==CASES.size(),"incomplete or mismatched semantic plan");
    }
}
