"""V124: closing Now Playing queue must retain its underlying expanded cascade.
Static contract also protects dismissal order and previously working interactions.
"""
from pathlib import Path
import hashlib, json, re

root=Path(__file__).resolve().parents[1]
channel='Beta' if 'Beta' in root.name else 'Stable'
src=root/'app/src/main/java/com/xingyu/music/MainActivity.java'
qa=root/'qa/android-project/app/src/main/java/com/xingyu/music/MainActivity.java'
main=src.read_text()
assert src.read_bytes()==qa.read_bytes(), 'MainActivity QA drift'
mod=(root/'app/build.gradle.kts').read_text()
assert f'versionCode = {1401 if channel=="Beta" else 1402}' in mod
assert f'versionName = "140-{channel.lower()}"' in mod
assert f'LunaxyMusic-V140-{channel}-debug.apk' in mod
assert f'applicationId = "com.xingyu.music{(".beta1" if channel=="Beta" else "")}"' in mod
# Opening the queue is a child overlay and MUST NEVER mutate its parent's dock state.
queue=main.split('FrameLayout queueButton = nowPlayingVectorButton(R.drawable.mc_playlist, 31, 48,')[1]
queue=queue.split('nowActionDock = new PlayerCascadeDock',1)[0]
tap=queue.split('queueButton.setOnClickListener(v -> {',1)[1].split('});',1)[0]
assert 'showPlaybackQueue();' in tap
assert 'nowActionDock.collapse(' not in tap
assert 'nowActionDock.setExpanded(' not in tap
# The separate long-press vinyl shortcut keeps its original behavior.
long_press=queue.split('queueButton.setOnLongClickListener(v -> {',1)[1].split('});',1)[0]
assert 'toggleVinylBrowse();' in long_press
# Back first dismisses an active modal; only the next Back collapses the dock.
back=main.split('private void handleBackNavigation() {',1)[1].split('@Override public void onBackPressed()',1)[0]
modal=back.index('if (modalOverlay != null && modalOverlay.getVisibility() == View.VISIBLE) {')
collapse=back.index('if (nowActionDock != null && nowActionDock.isExpanded()) {')
assert modal<collapse
assert re.search(r'hideModal\(\);\s*return;', back[modal:collapse])
assert 'nowActionDock.collapse(true);' in back[collapse:]
# An outside tap and a sheet drag use the same hideModal without touching the dock.
outside=main.split('private void installModalOutsideDismiss() {',1)[1].split('private void installFractionSheetDrag',1)[0]
assert 'hideModal();' in outside
assert 'nowActionDock' not in outside
hide=main.split('private void hideModal() {',1)[1].split('private void dismissModalNow()',1)[0]
assert 'nowActionDock' not in hide
sheet=main.split('private void installFractionSheetDrag(FrameLayout shell)',1)[1].split('private void hideModal()',1)[0]
assert 'withEndAction(this::hideModal)' in sheet
# Normal expanded dock/favorite/+ choreography remains untouched.
assert 'nowActionDock = new PlayerCascadeDock' in main
assert 'nowActionDock.isExpanded() && !nowActionDock.isSettledExpanded()' in main
assert 'nowFavoriteIcon.setFavoriteState(favorite, true)' in main
assert 'animateHeartBurst(nowFavoriteButton, Ui.PINK)' in main
assert 'animatePlayerAddTap(addToPlaylist)' in main
# Core audio path and private radio physics are untouched.
lock=json.loads((root/'tests/playback-chain-lock.json').read_text())
for path in ('app/src/main/java/com/xingyu/music/playback/PlaybackService.java',
             'app/src/main/java/com/xingyu/music/data/SourceCoordinator.java',
             'app/src/main/java/com/xingyu/music/data/AudioProviderHub.java'):
    assert hashlib.sha256((root/path).read_bytes()).hexdigest()==lock[path],path
print(f'PASS V124 {channel}: queue->Back/outside/drag retains cascade; next Back collapses; V123 core protected')
