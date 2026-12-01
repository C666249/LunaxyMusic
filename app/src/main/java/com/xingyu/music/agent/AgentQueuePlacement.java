package com.xingyu.music.agent;

import java.util.Locale;

/** Resolves queue placement without depending on Android or changing the playback engine. */
public final class AgentQueuePlacement {
    /** next (-1), end (-2) or zero-based insertion slot [0, queueSize]. */
    private AgentQueuePlacement() { }
    public static int resolve(String position, int insertIndex, int afterTrackNumber,
                              int beforeTrackNumber, int queueSize) {
        if (queueSize < 0) throw new IllegalArgumentException("无效的队列长度");
        String p = position == null ? "" : position.trim().toLowerCase(Locale.ROOT);
        boolean explicitIndex = insertIndex >= 0 || afterTrackNumber > 0 || beforeTrackNumber > 0;
        if (explicitIndex && ("next".equals(p) || "end".equals(p))) {
            // A supplied positional argument overrides the default next/end placement.
            p = "index";
        }
        if (p.isEmpty()) p = explicitIndex ? "index" : "next";
        if ("next".equals(p)) return -1;
        if ("end".equals(p)) return -2;
        if (!"index".equals(p)) throw new IllegalArgumentException("position 仅支持 next / end / index");
        int count = (insertIndex >= 0 ? 1 : 0) + (afterTrackNumber > 0 ? 1 : 0)
                + (beforeTrackNumber > 0 ? 1 : 0);
        if (count != 1) throw new IllegalArgumentException("只能指定 insert_index、after_track_number 或 before_track_number 其中一项");
        int slot = insertIndex >= 0 ? insertIndex : afterTrackNumber > 0 ? afterTrackNumber : beforeTrackNumber - 1;
        if (slot < 0 || slot > queueSize) throw new IllegalArgumentException("插入位置超出当前队列范围（共 " + queueSize + " 首）");
        return slot;
    }
}
