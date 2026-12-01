"""V122 source-only UI + channel-safety contracts. Run via python3 tests/V122PlayerCascadeRegressionTest.py."""
from pathlib import Path
import re, hashlib, zipfile
from xml.etree import ElementTree as ET

root = Path(__file__).resolve().parents[1]
channel='Beta' if 'Beta' in root.name else 'Stable'
source=root/'app/src/main/java/com/xingyu/music'
qa=root/'qa/android-project/app/src/main/java/com/xingyu/music'
main=(source/'MainActivity.java').read_text()
dock=(source/'ui/PlayerCascadeDock.java').read_text()
icon=(source/'ui/IconView.java').read_text()
mod=(root/'app/build.gradle.kts').read_text()
assert f'versionCode = {1401 if channel=="Beta" else 1402}' in mod
assert f'versionName = "140-{channel.lower()}"' in mod
assert f'applicationId = "com.xingyu.music{(".beta1" if channel=="Beta" else "")}"' in mod
assert f'LunaxyMusic-V140-{channel}-debug.apk' in mod
for java in source.rglob('*.java'):
    relative=java.relative_to(source)
    assert java.read_bytes()==(qa/relative).read_bytes(),f'QA Java mirror drift {relative}'
# One progress controller, inherited stagger choreography and responsive positions.
for required in ('ValueAnimator.ofFloat(progress, target)', '620f * Math.abs(target-progress)',
                 'ordering = {1, 2, 0, 3}', 'onSizeChanged(int w, int h',
                 'bloom.setMorph(shape)', 'heart.setAlpha(reveal)',
                 'child.setEnabled(progress > .92f)', 'float inner = outer * .51f',
                 'isSettledExpanded()', 'favorite.setContentDescription(value ?'):
    assert required in dock,required
for required in ('nowActionDock = new PlayerCascadeDock', 'nowActionDock.setOnClickListener',
                 'nowActionDock.isExpanded() && !nowActionDock.isSettledExpanded()',
                 'nowActionDock.collapse(true);', 'nowActionDock.collapse(false);',
                 'nowFavoriteIcon.setMingCuteHeart(false)',
                 'nowFavoriteIcon.setFavoriteState(favorite, true)',
                 'animateHeartBurst(nowFavoriteButton, Ui.PINK)',
                 'animatePlayerAddTap(addToPlaylist)',
                 'R.drawable.mc_miniplayer', 'R.drawable.mc_playlist',
                 'nowModeIcon.setImageResource(nowModeDrawable(mode))',
                 'nowModeIcon.setImageResource(nowModeDrawable(nextMode))',
                 'nowModeIcon.setImageResource(nowModeDrawable(initialMode))'):
    # initialMode is passed into construction rather than .setImageResource directly
    if 'nowModeIcon.setImageResource(nowModeDrawable(initialMode))'==required:
        assert 'nowPlayingVectorButton(nowModeDrawable(initialMode)' in main
    else: assert required in main,required
# Three control slot geometry and no hidden mode/queue in bottom controls.
transport=main.split('// V122 adopts the private-radio three-key geometry: previous/play/next only.')[1].split('// Synced lyric viewport.')[0]
assert transport.count('controls.addView(')==3
assert 'Ui.dp(this, 25)' in transport and 'Ui.dp(this, 70)' in transport
assert 'Color.WHITE' in transport and 'sizeNowPlayingGlyph(prev, 52)' in transport
assert 'sizeNowPlayingGlyph(next, 52)' in transport and 'setExpressivePlaybackMorph(true)' in transport
assert 'showPlaybackQueue()' not in transport and 'cyclePlayMode()' not in transport
# Repeat/shuffle, lyrics mini-window, queue are ACTUAL MingCute vectors, not AI-generated icons.
res=root/'app/src/main/res/drawable';qres=root/'qa/android-project/app/src/main/res/drawable'
for name in ('repeat','repeat_one','shuffle','miniplayer','playlist'):
    f=res/f'mc_{name}.xml'
    assert f.is_file() and f.read_bytes()==(qres/f.name).read_bytes()
    doc=ET.parse(f).getroot()
    assert doc.tag=='vector' and 'M' in f.read_text() and 'MingCute' in f.read_text()
assert 'Apache License 2.0' in (root/'RELEASE_NOTES_V122.md').read_text()
# Heart now has selectable SVG-derived geometry while original favorite mechanics are still intact.
assert 'if (mingCuteHeart)' in icon and 'setMingCuteHeart(boolean value)' in icon
assert 'favoriteAnimator = ValueAnimator.ofFloat(0f, 1f)' in icon
assert 'paint.setStyle(Paint.Style.FILL)' in icon
# Lock includes the playback/audio pipeline as shipped.
import json
lock=json.loads((root/'tests/playback-chain-lock.json').read_text())
for path in ('app/src/main/java/com/xingyu/music/playback/PlaybackService.java',
             'app/src/main/java/com/xingyu/music/data/AudioProviderHub.java',
             'app/src/main/java/com/xingyu/music/data/SourceCoordinator.java'):
    assert hashlib.sha256((root/path).read_bytes()).hexdigest()==lock[path]
print(f'PASS V122 {channel}: channel ID, full QA mirror, five-vector attribution, cascade, heart/plus, 3-key controls, playback chain')
