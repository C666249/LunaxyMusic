"""Exercise the production selection object and verify the Android-only wiring guards."""
from pathlib import Path
import subprocess
import tempfile
from v152_registry_fixture import fixture

root = Path(__file__).resolve().parents[1]
src = root / "app/src/main/java/com/xingyu/music"
main = (src / "MainActivity.java").read_text()
platform = main.split("private void importPlaylist(", 1)[1].split("private String playlistImportPlatform", 1)[0]
read = main.split("private void readPlaylistBundle(", 1)[1].split("private void showPlaylistOptions", 1)[0]
preview = platform.split("private void showPlaylistImportPreview", 1)[1]
fetch = platform.split("private void showPlaylistImportPreview", 1)[0]
assert "store.savePlaylist" not in fetch and "store.savePlaylist" not in read
assert fetch.index("if (!finishPlaylistImportRead(progress)) return;") < fetch.index("showPlaylistImportPreview(result")
assert read.index("if (!finishPlaylistImportRead(progress)) return;") < read.index("showPlaylistImportPreview(result")
assert "catch (Exception e) { last = e; p = null; }" in fetch  # failed track lookup after ID resolution isn't saved
assert fetch.index("if (result != null) showPlaylistImportPreview") < fetch.index('else showGlassMessage(platformLabel + "导入失败"')
assert "playlistImportProgress != progress" in fetch and "!progress.isAttachedToWindow()" in fetch
assert "playlistImportProgress = null;" in main.split("private void hideModal()", 1)[1].split("private void restoreSoftInputMode", 1)[0]
assert preview.count("store.savePlaylist(") == 1 and preview.index("confirm.setOnClickListener") < preview.index("store.savePlaylist(")
assert preview.index("card.isAttachedToWindow()") < preview.index("store.savePlaylist(")
assert "setOnClickListener(v -> hideModal())" in preview
assert "applyPageMistGlass(card, modalOverlay)" in fetch and "applyPageMistGlass(card, modalOverlay)" in preview
assert "presetValues(2)" in (src / "ui/LabLiquidGlassDrawable.java").read_text()
with tempfile.TemporaryDirectory(prefix="lunaxy-import-") as dest:
    _, jar = fixture(dest)
    files = [*(src / "model" / (name + ".java") for name in ("ImportedPlaylist", "Song", "SourceVariant")), src / "ui/PlaylistImportSelection.java",
             root / "tests/PlaylistImportSelectionTest.java"]
    subprocess.run(["javac", "--release", "17", "-encoding", "UTF-8", "-cp", str(jar), "-d", dest, *map(str, files)], check=True)
    subprocess.run(["java", "-cp", f"{dest}:{jar}", "com.xingyu.music.ui.PlaylistImportSelectionTest"], check=True)
print("PASS import wiring: cancel/stale/failure paths no-save, confirmation only, shared light mist")
