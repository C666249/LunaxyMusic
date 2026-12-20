package com.xingyu.music.ui;

import com.xingyu.music.model.ImportedPlaylist;
import com.xingyu.music.model.Song;
import java.util.List;

public final class PlaylistImportSelectionTest {
    private static void check(boolean ok, String description) {
        if (!ok) throw new AssertionError(description);
    }

    public static void main(String[] args) {
        Song intro = Song.fromJson(new org.json.JSONObject().put("id","1").put("source","wy").put("title","Intro"));
        Song live = Song.fromJson(new org.json.JSONObject().put("id","2").put("source","wy").put("title","Live"));
        ImportedPlaylist fetched = new ImportedPlaylist("wy:12345", "Winter", "wy",
                List.of(intro, live, intro), 41L);
        PlaylistImportSelection draft = new PlaylistImportSelection(fetched);
        check(draft.selectedCount() == 3 && draft.confirmedPlaylist() == fetched, "all defaults to original object");
        draft.toggle(1);
        ImportedPlaylist chosen = draft.confirmedPlaylist();
        check(chosen.songs.equals(List.of(intro, intro)), "selection preserves original order and repeated track positions");
        check(chosen.id.equals(fetched.id) && chosen.source.equals(fetched.source)
                && chosen.name.equals(fetched.name) && chosen.importedAt == 41L, "identity and timestamp retained");
        check(fetched.songs.equals(List.of(intro, live, intro)), "editing or abandoning the draft does not mutate fetched tracks");
        draft.toggleAll();
        check(draft.selectedCount() == 3, "partial selection → select all");
        draft.toggleAll();
        check(!draft.canConfirm(), "clearing nonempty preview disables confirm");
        try { draft.confirmedPlaylist(); throw new AssertionError("Empty selection saved"); }
        catch (IllegalStateException expected) {}
        draft.toggle(2);
        draft.toggle(-1); draft.toggle(999);
        check(draft.isSelected(2) && draft.confirmedPlaylist().songs.equals(List.of(intro)), "index-based pick and invalid index ignored");
        ImportedPlaylist empty = new ImportedPlaylist("local:empty", "Empty", "local", List.of(), 9);
        check(new PlaylistImportSelection(empty).confirmedPlaylist() == empty, "previous empty file import remains valid");
        System.out.println("PASS playlist draft: default, partial, order, duplicates, cancellation, identity, clear, empty file");
    }
}
