"""V129 structural and behavior contracts: no broad SeekBar box, compact-only vertical tightening."""
from pathlib import Path
import hashlib
root=Path(__file__).resolve().parents[1]
channel='Beta' if 'Beta' in root.name else 'Stable'
prod=root/'app/src/main/java/com/xingyu/music'
qa=root/'qa/android-project/app/src/main/java/com/xingyu/music'
for rel in ('MainActivity.java','ui/PlayerCascadeDock.java',
            'ui/FluidSeekProgressDrawable.java','ui/ThinSeekTrackDrawable.java'):
    assert (prod/rel).read_bytes()==(qa/rel).read_bytes(),f'QA drift: {rel}'
m=(prod/'MainActivity.java').read_text()
d=(prod/'ui/PlayerCascadeDock.java').read_text()
t=(prod/'ui/ThinSeekTrackDrawable.java').read_text()
p=(prod/'ui/FluidSeekProgressDrawable.java').read_text()
assert 'new com.xingyu.music.ui.ThinSeekTrackDrawable(' in m
assert 'new Drawable[]{remaining, nowSeekFlow}' in m
assert 'nativeTrack.setId(0, android.R.id.background)' in m
assert 'nativeTrack.setId(1, android.R.id.progress)' in m
assert 'new android.graphics.drawable.GradientDrawable()' not in m.split('nowSeekFlow = new FluidSeekProgressDrawable(',1)[1].split('content.addView(nowSeek, seekP)',1)[0]
assert 'float center = b.exactCenterY();' in t
assert 'line.set(b.left, center - radius, b.right, center + radius)' in t
assert 'canvas.drawRoundRect(line, radius, radius, paint);' in t
assert 'paint.setAlpha(Math.round(62f * alpha / 255f))' in t
assert 'radius = 1.2f * Math.max(.75f, density)' in t
assert 'void onDraw' not in t
assert 'cleanProgressColors(accent)' in (prod/'ui/LightSweepPainter.java').read_text()
assert 'state.motionElapsedMs(now)' in (prod/'ui/LightSweepPainter.java').read_text() and 'getLevel()/10000f' in p
assert 'nowSeek.setProgressDrawable(nativeTrack)' in m
assert 'nowSeek.setOnSeekBarChangeListener' in m
assert 'private void updateNowPlayingVerticalDensity(boolean full)' in m
mode_fn=m.split('private void setNowPlayingControlsMode(boolean full, boolean animate) {',1)[1].split('private void updateNowPlayingTransportSpacing(',1)[0]
assert mode_fn.index('updateNowPlayingVerticalDensity(full)') < mode_fn.index('if (nowFullControlsMode == full')
density=m.split('private void updateNowPlayingVerticalDensity(boolean full) {',1)[1].split('private void updateNowPlayingTransportSpacing(',1)[0]
for snippet in ('full ? 58 : 48','full ? 5 : 0','full ? 38 : 28','full ? 22 : 18',
                'nowSeek.setLayoutParams(p);','timestamps.setLayoutParams(p);'):
    assert snippet in density,snippet
assert 'favoriteP.height = Ui.dp(getContext(), full ? 58 : 48)' in d
assert 'Ui.dp(context, 52), Ui.dp(context, 48)' in d
assert 'Ui.dp(getContext(), 42), Ui.dp(getContext(), 58)' in d
assert 'Ui.dp(getContext(), 50), Ui.dp(getContext(), 58)' in d
assert 'full ? 2 : 25' in m
assert 'nowPlayIcon.setExpressivePlaybackMorph(true)' in m
assert 'nowFavoriteIcon.setMingCuteHeart(false)' in m
assert 'showPlaybackQueue();' in m
assert 'nowActionDock.setExpanded(true, true)' in m
assert 'nowActionDock.collapse(true)' in m
for grad in ('app/build.gradle.kts','qa/android-project/app/build.gradle.kts'):
    content=(root/grad).read_text()
    assert f'versionCode = {1401 if channel=="Beta" else 1402}' in content
    assert f'versionName = "140-{channel.lower()}"' in content
    assert f'LunaxyMusic-V140-{channel}-debug.apk' in content
assert f'applicationId = "com.xingyu.music{(".beta1" if channel=="Beta" else "")}"' in (root/'app/build.gradle.kts').read_text()
workflow=(root/'.github/workflows/build-agent-apk.yml').read_text()
assert 'tests/V128FlowingSeekTest.py' in workflow
assert 'tests/V129SeekTrackCompactDensityTest.py' in workflow
print(f'PASS V129 {channel}: 2.4dp central track; existing cover spectrum; compact -29dp; overview V128 geometry; playback preserved')
