"""V127: main player breathing room + white solid twinkling star -> slim heart.
Preserves existing full/compact transports and all playback/favorite/playlist handlers.
"""
from pathlib import Path
import re,hashlib
root=Path(__file__).resolve().parents[1]
channel='Beta' if 'Beta' in root.name else 'Stable'
main=(root/'app/src/main/java/com/xingyu/music/MainActivity.java').read_text()
dock=(root/'app/src/main/java/com/xingyu/music/ui/PlayerCascadeDock.java').read_text()
app=root/'app/src/main/java';qa=root/'qa/android-project/app/src/main/java'
for rel in ['com/xingyu/music/MainActivity.java','com/xingyu/music/ui/PlayerCascadeDock.java']:
    assert (app/rel).read_bytes()==(qa/rel).read_bytes(),rel
for grad in ['app/build.gradle.kts','qa/android-project/app/build.gradle.kts']:
    g=(root/grad).read_text()
    assert f'versionCode = {1401 if channel=="Beta" else 1402}' in g
    assert f'versionName = "140-{channel.lower()}"' in g
    assert f'LunaxyMusic-V140-{channel}-debug.apk' in g
assert 'content.setPadding(Ui.dp(this, 20), Ui.dp(this, 12), Ui.dp(this, 20), Ui.dp(this, 25))' in main
assert 'seekP.topMargin = 0; // V127' in main
assert 'ctrlP.topMargin = 0; // V127' in main
assert 'metaP.topMargin = Ui.dp(this, 5)' in main
assert 'primaryP.leftMargin = Ui.dp(this, 25)' in main
assert 'primaryP.rightMargin = Ui.dp(this, 25)' in main
assert 'full ? 2 : 25' in main
assert 'controls.addView(prev,' in main and 'controls.addView(play,' in main and 'controls.addView(next,' in main
assert 'nowFavoriteIcon.setMingCuteHeart(false)' in main
assert 'animateHeartBurst(nowFavoriteButton, Ui.PINK)' in main
assert 'animatePlayerAddTap(addToPlaylist)' in main
assert 'showPlaybackQueue()' in main
assert 'nowActionDock.setFullMode(true)' in main
assert 'nowActionDock.setFullMode(false)' in main
assert 'private static final class BloomGlyph' in dock
assert 'paint.setStyle(Paint.Style.FILL)' in dock and 'Paint.Style.STROKE' not in dock
assert '255+(hr-255)*blend' in dock and 'heartColor' in dock
assert 'private static final float[][] STAR' in dock
assert 'private static final float[][] HEART' in dock
assert 'getVisibility()==VISIBLE' in dock and 'isAttachedToWindow()' in dock
assert 'SpringMotion.isReducedMotion()' in dock
assert 'shimmer.setRepeatCount(ValueAnimator.INFINITE)' in dock
assert 'onDetachedFromWindow' in dock and 'shimmer.cancel()' in dock
assert 'setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO)' in dock
assert 'bloom.setMorph(shape)' in dock and 'heart.setAlpha(reveal)' in dock
assert 'float reveal = smooth((progress-.63f)/.32f)' in dock
assert 'Ui.dp(context, 38)' in dock and 'Ui.dp(context, 52)' in dock
assert 'progress-(.025f+.13f*k)' in dock
assert '.putBoolean(PLAYER_CONTROLS_PREF, full).apply()' in main
# The audio chain is guarded by the separate playback-chain lock test.
print(f'PASS V127 {channel}: compact, optical solid star with lifecycle-safe shimmer; 16dp vertical lift and +19dp bottom padding; original control logic preserved')
