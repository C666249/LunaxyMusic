package com.xingyu.music.agent;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Small bridge coordinator: existing player enqueue/move API only, never playback reset. */
public final class AgentQueueInsertion {
    private AgentQueueInsertion() { }

    public interface Port<S> {
        List<S> snapshot();
        int currentIndex();
        String key(S song);
        void enqueueEnd(S song);
        void move(int from, int to);
    }

    /** Insert BEFORE the 0-based slot; multiple inserts retain their input order. */
    public static <S> void insert(List<S> tracks, int insertIndex, Port<S> port) {
        if (tracks == null || tracks.isEmpty()) return;
        List<S> before = port.snapshot();
        if (insertIndex < 0 || insertIndex > before.size())
            throw new IllegalArgumentException("无效的播放队列插入位置");
        int current = port.currentIndex();
        String playing = current >= 0 && current < before.size() ? port.key(before.get(current)) : null;
        // Reject preflight before a partial edit could occur.
        for (S song : tracks) if (song != null && playing != null && playing.equals(port.key(song)))
            throw new IllegalArgumentException("不能把正在播放的歌曲作为待插入歌曲");
        int at = insertIndex;
        Set<String> inserted = new HashSet<>();
        for (S song : tracks) {
            if (song == null) continue;
            String key = port.key(song);
            if (key == null || !inserted.add(key)) continue;
            List<S> existing = port.snapshot();
            int old = indexOf(existing, key, port);
            if (old >= 0 && old < at) at--;
            port.enqueueEnd(song); // existing song relocates to end, no duplicates
            existing = port.snapshot();
            int from = indexOf(existing, key, port);
            if (from >= 0) {
                int to = Math.min(at, existing.size() - 1);
                port.move(from, to);
                at = to + 1;
            }
        }
    }

    private static <S> int indexOf(List<S> songs, String wanted, Port<S> port) {
        for (int i = 0; i < songs.size(); i++) if (wanted.equals(port.key(songs.get(i)))) return i;
        return -1;
    }
}
