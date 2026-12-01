"""V125: full vs compact Now Playing modes preserve original control instances and audio chain."""
from pathlib import Path
import hashlib,json,re
root=Path(__file__).resolve().parents[1]
channel='Beta' if 'Beta' in root.name else 'Stable'
java=root/'app/src/main/java/com/xingyu/music/MainActivity.java'
qa=root/'qa/android-project/app/src/main/java/com/xingyu/music/MainActivity.java'
dockFile=root/'app/src/main/java/com/xingyu/music/ui/PlayerCascadeDock.java'
dockQA=root/'qa/android-project/app/src/main/java/com/xingyu/music/ui/PlayerCascadeDock.java'
main=java.read_text(); dock=dockFile.read_text()
assert java.read_bytes()==qa.read_bytes()
assert dockFile.read_bytes()==dockQA.read_bytes()
code=1401 if channel=='Beta' else 1402
mod=(root/'app/build.gradle.kts').read_text()
assert f'versionCode = {code}' in mod
assert f'versionName = "140-{channel.lower()}"' in mod
assert f'applicationId = "com.xingyu.music{(".beta1" if channel=="Beta" else "")}"' in mod
assert f'LunaxyMusic-V140-{channel}-debug.apk' in mod
# The song information row is replaced ONLY on the active Now Playing > More sheet.
assert 'sourceRow == playerOverlay && isCurrentSong' in main
assert '"切换全览模式"' in main and '"切换收纳模式"' in main
assert '"歌曲信息".equals(action)' in main and 'showSongInfo(song)' in main
assert 'setNowPlayingControlsMode(true, true)' in main
assert 'setNowPlayingControlsMode(false, true)' in main
assert 'v125_player_full_controls' in main
assert 'getBoolean(PLAYER_CONTROLS_PREF, false)' in main
assert '.putBoolean(PLAYER_CONTROLS_PREF, full).apply()' in main
# Old narrow heart is used without changing its existing favorite fill/burst listener.
assert 'nowFavoriteIcon.setMingCuteHeart(false)' in main
assert 'nowFavoriteIcon.setFavoriteState(favorite, true)' in main
assert 'animateHeartBurst(nowFavoriteButton, Ui.PINK)' in main
assert 'animatePlayerAddTap(addToPlaylist)' in main
assert 'if (!nowFullControlsMode && (nowActionDock == null || !nowActionDock.isExpanded()))' in main
# The SAME actual buttons are reparented to full-mode edges; no second icon listeners/state.
mode=main.split('private void setNowPlayingControlsMode(boolean full, boolean animate) {',1)[1].split('private void detachNowPlayingAction(View child)',1)[0]
assert 'detachNowPlayingAction(nowFullModeButton)' in mode
assert 'detachNowPlayingAction(nowFullQueueButton)' in mode
assert 'nowFullTransportHost.addView(nowFullModeButton' in mode
assert 'nowFullTransportHost.addView(nowFullQueueButton' in mode
assert 'nowActionDock.addView(nowFullModeButton' in mode
assert 'nowActionDock.addView(nowFullQueueButton' in mode
assert 'nowActionDock.setFullMode(true)' in mode
assert 'nowActionDock.setFullMode(false)' in mode
assert 'nowActionDock.collapse(false)' in mode
assert 'new PlayerCascadeDock(' not in mode
assert 'buildNowPlaying(' not in mode
assert 'playback.' not in mode
# The original icon instances and listeners are created exactly once in buildNowPlaying.
player=main.split('private void buildNowPlaying() {',1)[1]
assert player.count('FrameLayout modeButton = nowPlayingVectorButton(')==1
assert player.count('FrameLayout queueButton = nowPlayingVectorButton(')==1
assert player.count('nowFavoriteButton = Ui.iconButton(')==1
assert player.count('FrameLayout addToPlaylist = Ui.iconButton(')==1
assert 'nowFullModeButton = modeButton;' in player
assert 'nowFullQueueButton = queueButton;' in player
# The three physical transport controls keep their icon sizes, colors, listeners and initial compact margins.
# V126 changes margin spacing in full overview only.
transport=main.split('// V122 adopts the private-radio three-key geometry: previous/play/next only.',1)[1].split('// Synced lyric viewport.',1)[0]
assert transport.count('controls.addView(')==3
assert 'controls.setGravity(Gravity.CENTER)' in transport
assert 'Ui.dp(this, 25)' in transport
assert 'Color.WHITE' in transport
assert 'sizeNowPlayingGlyph(prev, 52)' in transport
assert 'sizeNowPlayingGlyph(next, 52)' in transport
assert 'nowFullTransportHost.addView(controls, Ui.frame(-1, -1, Gravity.FILL))' in transport
assert 'content.addView(nowFullTransportHost, ctrlP);' in transport
assert 'setNowPlayingControlsMode(fullByPreference, false)' in transport
# The old left lyrics/center heart/right plus presentation and bottom mode/queue positions.
assert 'Gravity.START | Gravity.CENTER_VERTICAL' in dock
assert 'Gravity.END | Gravity.CENTER_VERTICAL' in dock
assert 'favorite.setContentDescription("收藏歌曲")' in dock
assert 'bloom.setVisibility(INVISIBLE)' in dock
assert 'bloom.setVisibility(VISIBLE)' in dock
assert 'if (fullMode) return;' in dock
assert 'ValueAnimator.ofFloat(progress, target)' in dock
assert 'bloom.setMorph(shape)' in dock
# The V124 layered queue -> expanded dock -> player navigation still exists.
assert 'showPlaybackQueue();' in player
back=main.split('private void handleBackNavigation() {',1)[1].split('@Override public void onBackPressed()',1)[0]
assert back.index('if (modalOverlay != null && modalOverlay.getVisibility() == View.VISIBLE)') < back.index('if (nowActionDock != null && nowActionDock.isExpanded())')
# Unmodified audio engines and storage models remain hash-locked.
lock=json.loads((root/'tests/playback-chain-lock.json').read_text())
for rel in ('app/src/main/java/com/xingyu/music/playback/PlaybackService.java',
            'app/src/main/java/com/xingyu/music/data/SourceCoordinator.java',
            'app/src/main/java/com/xingyu/music/data/AudioProviderHub.java'):
    assert hashlib.sha256((root/rel).read_bytes()).hexdigest()==lock[rel], rel
print(f'PASS V125 {channel}: slim heart, contextual mode action, persisted dual layouts, same three transport views, V124 queue hierarchy')
