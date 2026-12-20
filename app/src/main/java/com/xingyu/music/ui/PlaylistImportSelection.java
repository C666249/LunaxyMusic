package com.xingyu.music.ui;

import com.xingyu.music.model.ImportedPlaylist;
import com.xingyu.music.model.Song;

import java.util.ArrayList;
import java.util.BitSet;

/** An unsaved import selection. No source, storage, or preference mutation occurs in a draft. */
public final class PlaylistImportSelection {
    private final ImportedPlaylist source;
    private final BitSet excluded;

    public PlaylistImportSelection(ImportedPlaylist source) {
        this.source = source;
        excluded = new BitSet(source.songs.size());
    }

    public int size() { return source.songs.size(); }
    public Song songAt(int index) { return source.songs.get(index); }
    public boolean isSelected(int index) { return !excluded.get(index); }
    public int selectedCount() { return size() - excluded.cardinality(); }
    public boolean canConfirm() { return size() == 0 || selectedCount() > 0; }

    public void toggle(int index) {
        if (index >= 0 && index < size()) excluded.flip(index);
    }

    public void toggleAll() {
        if (excluded.isEmpty()) excluded.set(0, size());
        else excluded.clear();
    }

    public ImportedPlaylist confirmedPlaylist() {
        if (!canConfirm()) throw new IllegalStateException("No tracks selected");
        if (excluded.isEmpty()) return source;
        ArrayList<Song> kept = new ArrayList<>();
        for (int i = excluded.nextClearBit(0); i >= 0 && i < size(); i = excluded.nextClearBit(i + 1))
            kept.add(source.songs.get(i));
        return new ImportedPlaylist(source.id, source.name, source.source, kept, source.importedAt);
    }
}
