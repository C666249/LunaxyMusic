package com.xingyu.music.agent;
import java.nio.ByteBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/** Native Agent policy; never converts model prose into an executable action. */
final class AgentEvidence {
    private AgentEvidence() {}
    static String decode(byte[] bytes) {
        try {return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();}
        catch(java.nio.charset.CharacterCodingException e){throw new IllegalStateException("模型响应编码无效，请重试");}
    }
    /** Only a validated terminal length signal qualifies. Never infer this from model text. */
    static final class Truncated extends IllegalStateException {
        Truncated(){super("模型回复达到长度上限，未执行不完整指令");}
    }
    static void checkFinish(String reason,boolean calls) {
        if(reason==null||reason.isEmpty()||"null".equals(reason))return; // compatibility: full JSON
        if("stop".equals(reason)&&!calls||"tool_calls".equals(reason)&&calls)return;
        if("length".equals(reason))throw new Truncated();
        if("content_filter".equals(reason))throw new IllegalStateException("服务商未返回完整回复");
        throw new IllegalStateException("模型结束状态与响应内容不一致，未执行指令");
    }
    /** Quoted object names can contain verbs, ordinals and times. They identify
     * the object but must never be mistaken for another authorized action. */
    static String intentText(String input){return input.replaceAll("[《「“][^》」”]*[》」”]","《标题》");}
    static boolean any(String s,String... terms){for(String t:terms)if(s.contains(t))return true;return false;}
    // A queue can be a source, not an edit target. Remove only the playlist transfer
    // clause before testing for an additional, independently requested queue edit.
    private static String withoutPlaylistTransfer(String s){
        return s.replaceAll("(?:添加到|添加进|加入|加进|加到|放到|插入|写进)(?:我的)?(?:歌单|《[^》]+》歌单)","歌单");
    }
    static boolean queueIntent(String s){
        s=withoutPlaylistTransfer(s);
        return any(s,"添加","加入","加进","插入","插到","插在","加到","加在","加几首","加一首","加两首","加三首","加这","加那","加首","放到","放在","排到","排在","安排到","挪到","移到","移动","删除","移除","调整","撤销")
            && any(s,"播放列表","播放队列","待播","队列","接下来","下一首","下几首","后面","之前","之后","前面","下第","下两首","下三首","下四首","下五首","第几首","待播位置","队尾")
            && !any(s,"不要添加","别添加","不要加入","别加入","不要插入","别插入","不要删除","别删除","不要排","别排","不许排","不想排","禁止排","不要放到","别放到");
    }
    static boolean memoryQuery(String q){
        return (any(q,"印象里","印象中","平时","通常","平常","我一般")&&any(q,"爱听","喜欢听","常听","口味")
                &&any(q,"哪类","哪种","什么","哪些","啥","怎样")&&!any(q,"分析","推荐","根据","猜","播放记录"))
                ||any(q,"记住了","你记住","还记得","记得我","记下了","之前说","我说过","之前告诉","过去说","曾经说","偏好","记忆","长期口味","保存了")
                &&any(q,"什么","哪些","啥","哪种","有没","还记得","吗","列出","查看","看下","看看","读一下","查询","告诉我","回顾","记得我","之前说","保存的","记住的","记住了")
                && !any(q,"然后记住","请记住：","记住我喜欢","请记住我","帮我记住","改成","改为","换成","修改为","替换为","忘记我","忘掉我");
    }
    static boolean memoryEdit(String q){
        return any(q,"偏好","记忆","习惯","音乐规则","听歌规则")&&any(q,"改成","改为","换成","换为","修改为","更新为","替换为");
    }
    static boolean blocked(String q){
        return any(q,"不要操作","不许操作","不做任何操作","只解释","仅解释","假如","假设","举例说明","怎么使用","怎么操作","如何使用","为什么","不要执行","不用执行","不用修改","禁止修改","别修改");
    }
    // A time expression can be part of a question, refusal or correction.
    // It is neither an alarm request nor permission to pause immediately.
    static boolean positiveTimer(String raw){
        String q=java.text.Normalizer.normalize(intentText(raw),java.text.Normalizer.Form.NFKC).replaceAll("\\s+","");
        if(blocked(q)||any(q,"?","吗","请问","是否","能否","如果","怎么","如何","举例","比如","只是想了解",
                "没说","没有说","没让","没有让","没叫","没有叫","没要求","没有要求","没打算","不是要","不想","不希望","别再"))return false;
        return !q.matches("(?s).*(?:不要|不需要|不用|别|不许|不能|不可以|无需|禁止|不打算|不是让|不准|不必|不设置|先不)[^,。;]{0,18}(?:分钟|小时|定时|暂停|停止播放).*");
    }
    static boolean explicitTimerTail(String raw){
        if(!positiveTimer(raw))return false;
        String s=java.text.Normalizer.normalize(intentText(raw),java.text.Normalizer.Form.NFKC).replaceAll("\\s+","");
        return s.matches("(?:.*(?:[,。;]|然后|接着|并且|再|并))?(?:请|麻烦)?(?:帮我|给我)?(?:设置|设定|设)?"
                +"(?:[0-9]{1,3}|[零〇一二两三四五六七八九十百]{1,6})分钟后(?:暂停|停止播放)[。!]?");
    }
    static Set<String> required(String raw){
        String s=raw==null?"":intentText(raw).toLowerCase(Locale.ROOT).trim();
        Set<String> out=new LinkedHashSet<>();
        if(blocked(s))return out;
        // A negated timer tail is not a pause-now request either.
        s=s.replaceAll("(?:不要|不用|别|不许|无需)(?:再)?(?:设置|设定|设)?[0-9零〇一二两三四五六七八九十百半 ]+(?:分钟|个?小时)后(?:暂停|停止播放)","");
        if(memoryQuery(s)&&!any(s,"然后","再帮我","并播放","并加入","并设置","同时","之后再"))return out;
        if(memoryEdit(s)&&!any(s,"不要","怎么","如何","别改")){out.add("taste");return out;}
        if(s.contains("只允许编辑当前播放队列")){out.add("queue");return out;}
        if(s.contains("只允许向上一条指定的那一个本地歌单写入")||s.contains("只允许处理上一条已经明确列出的那几首")){out.add("playlist");return out;}
        if(s.startsWith("不要")||s.startsWith("别")||s.startsWith("不用")||s.startsWith("不需要"))return out;
        if(any(s,"撤销","回退")&&any(s,"上次","刚才","上一","队列","操作")){out.add("queue");return out;}
        if(queueIntent(s)&&!any(s,"怎么","如何","为什么")){
            out.add("queue");
            if(any(s,"并播放","然后播放","立即播放","直接播放"))out.add("play");
            if(any(s,"睡眠定时","定时关闭","定时停止","分钟后","小时后")&&positiveTimer(s))out.add("timer");
            if(any(s,"创建歌单","新建歌单","加入歌单","添加到歌单"))out.add("playlist");
            return out;
        }
        if(any(s,"播放列表","播放队列","播放清单","待播队列","队列里")&&
                !any(s.replace("播放列表","").replace("播放队列","").replace("播放清单",""),"播放","帮我放","放第","想听","切到","暂停","下一首","上一首","切换","移到","加入","添加","设置","定时"))return out;
        if(any(s,"查看","查询","读取","列出","显示","看看","告诉我","有哪些","有什么","是什么","什么歌","有多少首")
            && !any(s,"并播放","然后播放","并加入","然后加入","帮我播放","给我播放","创建","新建","删除","移除","添加","加入","插入","调整","切换","设置"))return out;
        if(any(s,"继续","接着放","恢复","下一曲","上一曲")&&s.length()<=4){out.add("control");return out;}
        if(any(s,"怎么","如何","为什么","是否已经","有没有播放","正在播放什么","正在放什么","什么歌","推荐一下","推荐几首")
            &&!any(s,"并播放","然后播放","并加入","然后加入","帮我播放","给我播放"))return out;
        if(!any(s,"不要播放","别播放","不播放","不要放","别放","不用播放","不要切","别切") &&
                any(s,"播放","放歌","放一首","放首","放一下","放点","来一首","来首","听一首","想听","给我放","帮我放","切歌","切到","下一首","上一首","暂停","继续播放","恢复播放","resume","pause","next track","play music")){
            if(any(s,"暂停","停止播放","继续播放","恢复播放","下一首","上一首","切歌","resume","pause","next track")
                &&!any(s,"下一首后","下一首前","下一首播放","下一首之后"))out.add("control");
            else if(!any(s,"播放队列","待播队列","接下来播放","稍后播放")||any(s,"并播放","然后播放","立即播放","直接播放","播放第一首"))out.add("play");
        }
        if(any(withoutPlaylistTransfer(s),"加入","添加","加进","插入","移到","移动","调整","编辑","删除","移除","去掉","撤销")
                &&any(s,"队列","接下来播放","待播","下一首后","下一首前"))out.add("queue");
        if(s.contains("歌单")&&any(s,"创建","新建","加入","添加","加进","写进","移除","去掉","删除","改名","重命名","重排","排序"))out.add("playlist");
        if(s.matches("(?:请|麻烦)?(?:帮我)?(?:取消定时|关闭定时器)[!。]?"))out.add("timer");
        if(any(s,"睡眠定时","定时关闭","定时停止","分钟后","小时后")){
            boolean positive=positiveTimer(s);
            if(positive)out.add("timer");
            if(!any(s,"现在播放","先播放","并播放")){
                out.remove("control");
                if(!positive&&s.contains("停止播放"))out.remove("play");
            }
        }
        if(out.contains("playlist")&&!any(s.replace("播放队列","").replace("播放列表","").replace("停止播放",""),
                "播放","帮我放","想听","切到","放首"))out.remove("play");
        if(any(s,"沉浸模式","常规模式","沉浸听歌")&&any(s,"切换","开启","打开","关闭","设为","改为"))out.add("mode");
        if(!memoryQuery(s)&&!any(s,"不要记住","别记住","不用记住","不要忘记","别忘记","不要删除","别删除","别忘掉","不要保存","不要清除")
                && (any(s,"记住","记下","保存偏好","清除偏好","忘记","忘掉","删除记忆","删除音乐记忆")&&any(s,"音乐","听歌","风格","歌手","偏好","喜欢","不喜欢","习惯","记忆","听","推荐","规则")))out.add("taste");
        if((s.startsWith("放")||s.startsWith("播")||s.startsWith("帮我放"))&&!any(s,"队列","不要","别放")&&out.isEmpty())out.add("play");
        if(s.startsWith("不要")||s.startsWith("别")||s.startsWith("不用")||s.startsWith("不需要"))out.clear();
        return out;
    }
    static String category(String name,String action){
        return switch(name){
            case "play_music","play_playlist","play_selected_track" -> "play";
            case "add_to_favorites" -> "favorites";
            case "playback_control" -> "control";
            case "edit_play_queue" -> "play_at".equals(action)?"play":"queue";
            case "add_to_queue","build_smart_queue","undo_last_music_action" -> "queue";
            case "create_playlist","rename_playlist","delete_playlist","add_songs_to_playlist","remove_songs_from_playlist","reorder_playlist" -> "playlist";
            case "set_sleep_timer" -> "timer";case "set_listening_mode" -> "mode";case "update_taste_preference","remember_music_preference","forget_music_memory" -> "taste";
            default -> "";
        };
    }
    private static final java.util.regex.Pattern CLAIM=java.util.regex.Pattern.compile(
            "(?:已(?:经)?|刚刚?|确实|成功)(?:帮你|为你|帮您|为您|都|全部|成功|顺利|完成)?"
            +"(?:删除|删掉|移除|创建|新建|添加|加入|调整|切换|切歌|播放|暂停|保存|收藏|移动|更新|重命名|清空|设置|撤销|处理|执行|搞定|完成|安排|清除|取消|修改|排在|放在|排到|放到|插入|记住|忘记)");
    static boolean challengesAction(String q){
        String s=intentText(q);
        return any(s,"你确定","真的","没","未","成功了","失败","明明","到底","根本","是否已经","了吗")
                &&any(s,"删","移除","清空","改名","放进","加入","添加","设置","移动","调整","撤销","保存","执行");
    }
    static boolean claimsAction(String s){
        if(s==null)return false;
        s=s.replaceAll("[\\s*#_`~]","");
        // Do not require the claim to consume the rest of the response:
        // a final Chinese full stop, citation or next sentence is not evidence.
        return CLAIM.matcher(s).find()||s.matches("(?is).*(?:我(?:这就|马上|会|来|正在|现在就|立刻|稍后)|马上|正在为你|这就为你|准备为你)(?:给你|帮你|为您|为你|继续|去)?(?:处理|安排|放到|加入|添加|调整|设置|保存|移除|删除|执行|播放|切换|收藏|移动|核对|查看|读取|搜索|查询).*")
                ||s.matches("(?is).*(?:请稍等|稍等片刻|已安排|已处理|已执行|已经搞定|全部完成|操作成功|已撤销|已清除|已改名|已调整|已经完成|已完成|已移至|已放在|已排在|已挪到|已记住|已忘记|已取消|删掉了|已成功|删除成功|已搞定|已更改|已更新|安排好了|安排妥当).*")
                ||s.matches("(?is).*(?:删除|调整|更改|加入|排好|取消|添加|移除|移动|保存|写入|修改|撤销|设置|播放|暂停|记住|完成)(?:了|完毕|成功|好了|完成).*")
                ||s.matches("(?is).*(?:i(?:'ve|have|will|am)(?:added|removed|deleted|set|queued|saved|playing|done)|^(?:done|completed|搞定|完成了|好了)[。!！.]?$).*")
                ||s.matches("(?s).*(?:已(?:经|为你|帮你|成功|全部|都)?[^。！？\\n]{0,18}(?:收藏|存入|保存|标红心|点亮红心)|(?:收藏|保存|加到收藏|加入收藏)(?:了|成功|完成|好啦|好了|完毕)|已在收藏).*")
                ||s.matches("(?s).*(?:让我|我来|我先|我会|我马上|我现在|正在)(?:帮你|给你)?(?:检查|核对|查询|查看|确认|读取|添加|收藏)[^。！？\\n]{0,30}(?:收藏|列表|歌曲|队列)[。！.]*$")
                ||s.matches("(?s).*(?:已经|已为你|已帮你|已成功|成功|已开始|已完成)[^。！？\\n]{0,12}(?:播放|放歌|放上|切换|切歌|暂停|创建|新建|添加|加入|删除|移除|设置|调整|保存|撤销).*")
                ||s.matches("(?s).*(?:正在为你播放|正在播放).*")
                ||s.matches("(?s).*(?:播放|切歌|暂停|创建歌单|添加歌曲|设置定时)[^。！？\\n]{0,12}(?:成功|完成|好了).*");
    }
    static boolean permits(String tool,String action,String input){
        String c=category(tool,action);
        if(c.isEmpty())return true;
        if(!required(input).contains(c))return false;
        String q=input==null?"":intentText(input).toLowerCase(Locale.ROOT);
        if("undo_last_music_action".equals(tool))return any(q,"撤销","回退")&&!any(q,"不要撤销","别撤销");
        if("playlist".equals(c)){
            boolean wholeList=any(q,"删除歌单","删除这个歌单","删除名为","删掉歌单")
                    &&!any(q,"歌曲","这首","那首","歌单里","歌单中","从","不要删","别删")
                    &&!q.matches(".*歌单(?:名为|叫)?《标题》(?:里|中|内|的).*");
            if("delete_playlist".equals(tool))return wholeList;
            if("rename_playlist".equals(tool))return any(q,"改名","重命名")&&!any(q,"别改名","不要改名");
            if("create_playlist".equals(tool))return any(q,"创建","新建")&&!any(q,"不要创建","不要新建");
            if("reorder_playlist".equals(tool))return any(q,"重排","排序","调整顺序")&&!any(q,"不要排","不要调整");
            if("remove_songs_from_playlist".equals(tool))return !wholeList&&any(q,"移除","去掉","删掉","删除")&&!any(q,"不要删","别删","不要移除","别移除");
            if("add_songs_to_playlist".equals(tool))return any(q,"添加","加入","加进","写进")&&!any(q,"不要添加","不要加入","别加入");
            return false;
        }
        if("edit_play_queue".equals(tool)&&!"remove".equals(action)&&!"move".equals(action)&&!"play_at".equals(action))return false;
        if("edit_play_queue".equals(tool)&&"remove".equals(action))return any(q,"删除","移除","去掉")&&!any(q,"不要删除","别删除","不要移除");
        if("edit_play_queue".equals(tool)&&"move".equals(action))return any(q,"移动","移到","挪到","调整","排序")&&!any(q,"不要移动","别移动");
        if("add_to_queue".equals(tool)||"build_smart_queue".equals(tool))return !any(q,"撤销","回退","不要添加","不要加入","别加入")&&any(q,"加","插","放到","放在","排到","排在","安排到","加入队列");
        if("remember_music_preference".equals(tool))return (any(q,"记住","记下","保存偏好")||memoryEdit(q))&&!memoryQuery(q)&&!any(q,"不要记住","别记住","不要保存");
        if("forget_music_memory".equals(tool))return any(q,"忘记","忘掉","清除偏好","删除记忆","删除音乐记忆")&&!memoryQuery(q);
        if("update_taste_preference".equals(tool))return any(q,"保存偏好","清除偏好","默认曲风","避开歌手")&&!memoryQuery(q);
        if("play_playlist".equals(tool))return q.contains("歌单");
        if("edit_play_queue".equals(tool)&&"play_at".equals(action))return any(q,"队列","第","列表");
        if("playback_control".equals(tool)){
            if(any(q,"暂停","停止播放","pause")&&!any(q,"继续","恢复","resume"))return "pause".equals(action);
            if(any(q,"下一首","下一曲","next track"))return "next".equals(action);
            if(any(q,"上一首","上一曲"))return "previous".equals(action);
            if(any(q,"继续","恢复","resume","接着放"))return "resume".equals(action);
        }
        return true;
    }
    static boolean playbackReady(boolean connected,boolean preparing,String key,String error,boolean playing,boolean wantPlaying,String target,long position,String previousKey,long previousPosition){
        return connected&&!preparing&&key!=null&&!key.isEmpty()&&(error==null||error.isEmpty())
            &&(target==null||target.isEmpty()||target.equals(key))&&playing==wantPlaying
            &&(!wantPlaying||key.equals(previousKey)&&previousPosition>=0&&position>previousPosition);
    }
    static java.util.List<String> expectedQueue(java.util.List<String> before,java.util.List<String> selected,int index,int placement){
        java.util.List<String> out=new java.util.ArrayList<>(before);
        String current=index>=0&&index<before.size()?before.get(index):null;
        if(current!=null&&selected.contains(current))throw new IllegalArgumentException("目标包含正在播放的歌曲");
        if(placement>=0){
            int at=placement;for(String key:new LinkedHashSet<>(selected)){
                int old=out.indexOf(key);if(old>=0){out.remove(old);if(old<at)at--;}
                at=Math.max(0,Math.min(at,out.size()));out.add(at++,key);
            }
        }else if(placement==-1){
            java.util.List<String> reverse=new java.util.ArrayList<>(new LinkedHashSet<>(selected));java.util.Collections.reverse(reverse);
            for(String key:reverse){out.remove(key);int at=current==null?0:out.indexOf(current)+1;out.add(Math.min(at,out.size()),key);if(current==null)current=key;}
        }else{for(String key:new LinkedHashSet<>(selected)){out.remove(key);out.add(key);}}
        return out;
    }
}
