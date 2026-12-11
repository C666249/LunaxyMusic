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
    static void checkFinish(String reason,boolean calls) {
        if(reason==null||reason.isEmpty()||"null".equals(reason))return; // compatibility: full JSON
        if("stop".equals(reason)&&!calls||"tool_calls".equals(reason)&&calls)return;
        if("length".equals(reason))throw new IllegalStateException("模型回复达到长度上限，未执行不完整指令");
        if("content_filter".equals(reason))throw new IllegalStateException("服务商未返回完整回复");
        throw new IllegalStateException("模型结束状态与响应内容不一致，未执行指令");
    }
    static boolean any(String s,String... terms){for(String t:terms)if(s.contains(t))return true;return false;}
    static Set<String> required(String raw){
        String s=raw==null?"":raw.toLowerCase(Locale.ROOT).trim();
        Set<String> out=new LinkedHashSet<>();
        if(any(s,"怎么","如何","为什么","是否已经","有没有播放","正在播放什么","正在放什么","什么歌","推荐一下","推荐几首")
            &&!any(s,"并播放","然后播放","并加入","然后加入","帮我播放","给我播放"))return out;
        if(!any(s,"不要播放","别播放","不播放","不要放","别放","不用播放","不要切","别切") &&
                any(s,"播放","放歌","放一首","放首","放一下","放点","来一首","来首","听一首","想听","给我放","帮我放","切歌","切到","下一首","上一首","暂停","继续播放","恢复播放","resume","pause","next track","play music")){
            if(any(s,"暂停","停止播放","继续播放","恢复播放","下一首","上一首","切歌","resume","pause","next track")
                &&!any(s,"下一首后","下一首前","下一首播放","下一首之后"))out.add("control");
            else if(!any(s,"播放队列","待播队列","接下来播放","稍后播放")||any(s,"并播放","然后播放","立即播放","直接播放","播放第一首"))out.add("play");
        }
        if(any(s,"加入","添加","加进","插入","移到","移动","调整","删除","移除","去掉","撤销")&&any(s,"队列","接下来播放","待播","下一首后","下一首前"))out.add("queue");
        if(s.contains("歌单")&&any(s,"创建","新建","加入","添加","加进","写进","移除","去掉","删除","改名","重命名","重排","排序"))out.add("playlist");
        if(any(s,"睡眠定时","定时关闭","定时停止","分钟后","小时后")){out.add("timer");if(!any(s,"现在播放","先播放","并播放"))out.remove("control");}
        if(any(s,"沉浸模式","常规模式","沉浸听歌")&&any(s,"切换","开启","打开","关闭","设为","改为"))out.add("mode");
        if(any(s,"记住","保存偏好","清除偏好")&&any(s,"风格","歌手","偏好","喜欢","不喜欢"))out.add("taste");
        if(s.startsWith("不要")||s.startsWith("别")||s.startsWith("不用")||s.startsWith("不需要"))out.clear();
        return out;
    }
    static String category(String name,String action){
        return switch(name){
            case "play_music","play_playlist" -> "play";
            case "playback_control" -> "control";
            case "edit_play_queue" -> "play_at".equals(action)?"play":"queue";
            case "add_to_queue","build_smart_queue","undo_last_music_action" -> "queue";
            case "create_playlist","rename_playlist","delete_playlist","add_songs_to_playlist","remove_songs_from_playlist","reorder_playlist" -> "playlist";
            case "set_sleep_timer" -> "timer";case "set_listening_mode" -> "mode";case "update_taste_preference" -> "taste";
            default -> "";
        };
    }
    static boolean claimsAction(String s){
        return s!=null&&(s.matches("(?s).*(?:已经|已为你|已成功|成功|已开始|已完成|已添加|已创建|已设置|已切换|已暂停|已播放|正在播放)[^。！？\\n]{0,36}(?:播放|放歌|切歌|暂停|歌单|队列|定时|歌曲|提醒|模式).*")
                ||s.matches("(?s).*(?:播放|切歌|暂停|创建歌单|添加歌曲|设置定时)[^。！？\\n]{0,18}(?:成功|完成|好了).*"));
    }
}
