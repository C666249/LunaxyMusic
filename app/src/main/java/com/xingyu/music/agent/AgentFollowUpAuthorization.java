package com.xingyu.music.agent;

import java.util.Locale;

/** A short confirmation is valid only when the immediately preceding assistant turn
 * explicitly asks to perform a concrete music-library action. It never grants broad
 * permission beyond the just-proposed scoped action.
 */
public final class AgentFollowUpAuthorization {
    private AgentFollowUpAuthorization() { }

    public static String contextualRequest(String userText, String previousAssistant) {
        String original = userText == null ? "" : userText.trim();
        if (original.isEmpty()) return original;
        String key = original.toLowerCase(Locale.ROOT).replaceAll("[！!。.,，\s]+", "");
        boolean affirmative = key.equals("确认") || key.equals("确认加入") || key.equals("加吧")
                || key.equals("好的") || key.equals("好") || key.equals("可以")
                || key.equals("立即加入") || key.equals("确认执行");
        if (!affirmative || previousAssistant == null) return original;
        String context = previousAssistant.trim();
        // Mere mention of a playlist is not permission to write to it.
        boolean requestedConfirmation = context.contains("回复") || context.contains("请确认")
                || context.contains("确认加入") || context.contains("要我") || context.contains("是否加入")
                || context.contains("确认移除") || context.contains("确认删除") || context.contains("是否移除")
                || context.contains("是否删除") || context.contains("是否继续") || context.contains("立即执行");
        if (!requestedConfirmation) return original;

        boolean addPlaylist = context.contains("加入歌单") || context.contains("加进") && context.contains("歌单")
                || context.contains("写进") && context.contains("歌单")
                || context.contains("加入") && context.contains("目标歌单");
        if (addPlaylist) {
            return "我明确确认把上一条建议的真实歌曲加入歌单。"
                    + "只允许向上一条指定的那一个本地歌单写入已核对的歌曲。"
                    + "请优先一次调用 add_songs_to_playlist；可传 song_queries（歌手 - 歌名）"
                    + "或已获得的 song_refs。找不到原定对象就停止并说明原因。";
        }

        boolean removePlaylist = (context.contains("移除") || context.contains("删除") || context.contains("去掉"))
                && context.contains("歌单")
                && (context.contains("歌曲") || context.contains("这首") || context.contains("这两首") || context.contains("那几首"));
        if (removePlaylist) {
            return "我明确确认从上一条提到的本地歌单移除那些已列出的歌曲。"
                    + "只允许处理上一条已经明确列出的那几首，不得扩大范围。"
                    + "请优先执行 remove_songs_from_playlist；如缺少 song_ref，可先读取该歌单或按 song_queries 严格匹配。";
        }

        boolean queueEdit = context.contains("接下来播放") || context.contains("播放队列") || context.contains("待播队列")
                || context.contains("队列") && (context.contains("删除") || context.contains("移动") || context.contains("切到"));
        if (queueEdit) {
            return "我明确确认执行上一条已经提议的播放队列编辑操作。"
                    + "只允许编辑当前播放队列，不得删除歌单或改动无关内容。"
                    + "请立即执行 edit_play_queue 或 add_to_queue。";
        }
        return original;
    }
}
