"""V128: current-track halo palette/phase is reused in the filled player SeekBar."""
from pathlib import Path
import hashlib
root=Path(__file__).resolve().parents[1]
channel='Beta' if 'Beta' in root.name else 'Stable'
prod=root/'app/src/main/java/com/xingyu/music'
qa=root/'qa/android-project/app/src/main/java/com/xingyu/music'
for rel in ('MainActivity.java','ui/FluidTrackHaloDrawable.java','ui/FluidSeekProgressDrawable.java'):
    assert (prod/rel).read_bytes()==(qa/rel).read_bytes(), f'QA drift: {rel}'
m=(prod/'MainActivity.java').read_text()
h=(prod/'ui/FluidTrackHaloDrawable.java').read_text()
p=(prod/'ui/FluidSeekProgressDrawable.java').read_text()
for snip in ('coverSweepColors(accent, lightAppearance)','public static int[] coverSweepColors',
             'new SweepGradient(cx, cy, coverSweepColors'):
    assert snip in h, snip
for snip in ('cleanProgressColors(accent)',
             'state.motionElapsedMs(now)', 'state.isTransitioning(now)',
             'if(!rendering || !isVisible() || state==null)', 'scheduleSelf(this', 'unscheduleSelf(this)',
             'SpringMotion.isReducedMotion()', 'getLevel()/10000f',
             'Math.max(1f,width)', 'new LinearGradient(0f,0f,1f,0f',
             'Shader.TileMode.REPEAT', 'onLevelChange(int level)',
             'public void setRendering(boolean enabled)', 'public void refreshState()'):
    assert snip in (p + (prod/'ui/LightSweepPainter.java').read_text()), snip
assert 'android.graphics.drawable.LayerDrawable nativeTrack' in m
assert 'nativeTrack.setId(1, android.R.id.progress)' in m
assert 'nowSeek.setProgressDrawable(nativeTrack)' in m
assert 'nowSeek.setProgressTintList(null)' in m
assert 'nowSeek.setThumbTintList(ColorStateList.valueOf(color))' in m
assert 'nowSeek.setThumbTintList(ColorStateList.valueOf(nowAccent))' in m
assert 'nowSeek.setProgressTintList(ColorStateList.valueOf' not in m
assert 'nowSeekFlow.bindState(currentHighlightState())' in m
assert 'nowSeekFlow.setRendering(false)' in m
assert 'nowSeekFlow.setRendering(playerVisualsResumed)' in m
assert 'playerVisualsResumed = false;' in m
assert 'playerVisualsResumed = true;' in m
assert 'nowSeekFlow.refreshState()' in m
assert 'nowSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener()' in m
assert 'playback.seekTo((long) (snap.durationMs * (b.getProgress() / 1000d)))' in m
assert 'nowSeek.setProgress((int) Math.min(1000, s.positionMs * 1000 / s.durationMs))' in m
assert 'seekP.topMargin = 0; // V127' in m
assert 'ctrlP.topMargin = 0; // V127' in m
assert 'full ? 2 : 25' in m
assert 'nowActionDock = new PlayerCascadeDock' in m
for gradle in ('app/build.gradle.kts','qa/android-project/app/build.gradle.kts'):
    data=(root/gradle).read_text()
    assert f'versionCode = {1401 if channel=="Beta" else 1402}' in data
    assert f'versionName = "140-{channel.lower()}"' in data
    assert f'LunaxyMusic-V140-{channel}-debug.apk' in data
assert 'python3 tests/V128FlowingSeekTest.py' in (root/'.github/workflows/build-agent-apk.yml').read_text()
print(f'PASS V128 {channel}: shared cover spectrum, native SeekBar levels, bound playback clock, pause/lifecycle and track safety')
