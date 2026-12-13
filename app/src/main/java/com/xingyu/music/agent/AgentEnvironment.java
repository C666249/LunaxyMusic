package com.xingyu.music.agent;

import com.xingyu.music.data.RecommendationEngine;
import com.xingyu.music.model.ImportedPlaylist;
import com.xingyu.music.model.Song;

import org.json.JSONObject;

import java.util.List;

/** Narrow app bridge exposed to the Agent tool layer. Keeps model/provider code independent from MainActivity. */
public interface AgentEnvironment {
    List<Song> agentRecent();
    List<Song> agentFavorites();
    default List<Song> agentStoredFavorites(){return agentFavorites();}
    default void agentSaveFavorites(List<Song> ordered,List<Song> added){
        throw new IllegalArgumentException("当前环境不能保存收藏");
    }
    List<ImportedPlaylist> agentPlaylists();
    RecommendationEngine.PersonalizationInsights agentInsights();
    /** Read-only compact listening evidence; optional bridge keeps older environments compatible. */
    default JSONObject agentListeningAnalysis(int days, int limit) {
        return new JSONObject();
    }

    List<Song> agentRecommendations(String mode, int limit) throws Exception;
    default List<Song> agentRecommendations(String mode, int limit, String style) throws Exception {
        return agentRecommendations(mode, limit);
    }
    /** Read the category of a public playlist, never import or save it. */
    record CategoryTracks(String category,String playlistId,List<Song> tracks){}
    default CategoryTracks agentCategoryRecommendations(String style)throws Exception{return null;}
    List<Song> agentSearchCatalog(String query, int limit) throws Exception;
    default List<Song> agentSearchByLyric(String snippet, int limit) throws Exception {
        return java.util.Collections.emptyList();
    }
    default List<Song> agentFindSimilarSongs(Song seed, String style, int limit) throws Exception {
        return java.util.Collections.emptyList();
    }


    // Saved-playlist capabilities. Mutations return the fresh persisted snapshot so the
    // Agent can report the real result rather than assuming a UI action succeeded.
    List<ImportedPlaylist> agentCreatePlaylist(String name);
    List<ImportedPlaylist> agentRenamePlaylist(String playlistId, String newName);
    List<ImportedPlaylist> agentDeletePlaylist(String playlistId);
    List<ImportedPlaylist> agentAddSongsToPlaylist(String playlistId, List<Song> songs);
    List<ImportedPlaylist> agentRemoveSongsFromPlaylist(String playlistId, List<String> songKeys);
    List<ImportedPlaylist> agentSetPlaylistOrder(String playlistId, List<Song> ordered);

    // Playback queue capabilities. All mutations are executed on the player/main thread.
    JSONObject agentPlaybackState();
    List<Song> agentQueueSnapshot();
    void agentPlaySong(Song song);
    void agentPlayQueue(List<Song> songs, int startIndex);
    void agentQueueAdd(List<Song> songs, String position);
    /** Insert multiple tracks before the zero-based insertIndex; current playback is preserved. */
    default void agentQueueInsertAt(List<Song> songs, int insertIndex) {
        // Compatible fallback for external/older bridges. The app overrides this atomically.
        if (songs == null || songs.isEmpty()) return;
        for (Song song : songs) {
            List<Song> before = agentQueueSnapshot();
            agentQueueAdd(java.util.Collections.singletonList(song), "end");
            List<Song> after = agentQueueSnapshot();
            int from = -1;
            for (int i = 0; i < after.size(); i++)
                if (song != null && after.get(i) != null && song.key().equals(after.get(i).key())) from = i;
            if (from >= 0) agentQueueMove(from, Math.max(0, Math.min(insertIndex++, after.size()-1)));
        }
    }
    /** Production serializes the final compare, native edits and readback with manual UI actions. */
    default void agentRunMusicEdit(Runnable edit) { edit.run(); }
    void agentQueueRemove(int index);
    void agentQueueMove(int from, int to);
    void agentQueuePlayAt(int index);
    void agentPlaybackAction(String action);
    default void agentSetListeningMode(boolean immersive) { }
    default boolean agentIsImmersiveMode() { return false; }
    /** Exact existing PlaybackService sleep timer; 0 cancels, no new scheduling stack. */
    default void agentSetSleepTimerMinutes(int minutes) { }
    default long agentSleepTimerRemainingMs() { return 0L; }
    void agentOpenExternalBrowser(String target);
}
