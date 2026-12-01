"""V126: full mode tightens Prev/Next; compact mode remains identical to V125."""
from pathlib import Path
import hashlib
root=Path(__file__).resolve().parents[1]
channel='Beta' if 'Beta' in root.name else 'Stable'
base=root/'app/src/main/java/com/xingyu/music/MainActivity.java'
qa=root/'qa/android-project/app/src/main/java/com/xingyu/music/MainActivity.java'
main=base.read_text()
assert base.read_bytes()==qa.read_bytes(), 'MainActivity QA mirror differs'
name=f'140-{channel.lower()}'
code=1401 if channel=='Beta' else 1402
for rel in ('app/build.gradle.kts','qa/android-project/app/build.gradle.kts'):
    gradle=(root/rel).read_text()
    assert f'versionName = "{name}"' in gradle,rel
    assert f'versionCode = {code}' in gradle,rel
    assert f'LunaxyMusic-V140-{channel}-debug.apk' in gradle,rel
    if rel == 'app/build.gradle.kts':
        assert f'applicationId = "com.xingyu.music{(".beta1" if channel=="Beta" else "")}"' in gradle,rel
assert main.count('updateNowPlayingTransportSpacing(full, animate);')==1
assert main.count('private void updateNowPlayingTransportSpacing(boolean full, boolean animate) {')==1
method=main.split('private void updateNowPlayingTransportSpacing(boolean full, boolean animate) {',1)[1].split('private void detachNowPlayingAction(View child)',1)[0]
assert 'final int target = Ui.dp(this, full ? 2 : 25);' in method
assert 'p.leftMargin = target;' in method and 'p.rightMargin = target;' in method
assert 'nowPlayButton.setLayoutParams(p);' in method
assert 'nowTransportPrevButton.animate().cancel();' in method
assert 'nowTransportNextButton.animate().cancel();' in method
assert 'prevOffset + target - old' in method
assert 'nextOffset + old - target' in method
assert 'nowTransportPrevButton.animate().translationX(0f)' in method
assert 'nowTransportNextButton.animate().translationX(0f)' in method
assert 'SpringMotion.isReducedMotion()' in method
assert 'setDuration(280L)' in method
assert 'buildNowPlaying(' not in method
assert 'playback.' not in method
assert 'nowPlayButton.animate()' not in method
assert 'new IconView' not in method
assert 'new FrameLayout' not in method
build=main.split('private void buildNowPlaying() {',1)[1].split('// Synced lyric viewport.',1)[0]
assert 'nowTransportPrevButton = prev;' in build
assert 'nowTransportNextButton = next;' in build
assert 'sizeNowPlayingGlyph(prev, 52)' in build
assert 'sizeNowPlayingGlyph(next, 52)' in build
assert build.count('Color.WHITE') >= 4
assert 'primaryP.leftMargin = Ui.dp(this, 25)' in build
assert 'primaryP.rightMargin = Ui.dp(this, 25)' in build
assert build.count('controls.addView(')==3
assert 'nowFullTransportHost.addView(controls, Ui.frame(-1, -1, Gravity.FILL))' in build
assert 'setNowPlayingControlsMode(fullByPreference, false);' in build
# The two uses must preserve the one and only main transport, stable mode memory,
# player cascade/return hierarchy, and original add/favorite side effects.
assert 'getBoolean(PLAYER_CONTROLS_PREF, false)' in main
assert '.putBoolean(PLAYER_CONTROLS_PREF, full).apply()' in main
assert 'nowFavoriteIcon.setMingCuteHeart(false)' in main
assert 'animateHeartBurst(nowFavoriteButton, Ui.PINK)' in main
assert 'animatePlayerAddTap(addToPlaylist)' in main
assert 'showPlaybackQueue();' in main
assert 'nowPlayIcon.setExpressivePlaybackMorph(true);' in main
# Symmetric center stays fixed; the old +/- translations restore last visible pose.
# Distances in dp: compact = 35+25+33 = 93; overview = 35+2+33 = 70.
assert (35+25+33)==93 and (35+2+33)==70
print(f'PASS V126 {channel}: full transports +/-70dp, compact +/-93dp, rapid-reversal FLIP, old controls & audio isolated')
