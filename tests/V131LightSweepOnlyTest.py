"""V131 requirements: V129 baseline, only B Light Sweep; mini 2dp and no thumb."""
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
ch='Beta' if 'Beta' in ROOT.name else 'Stable'
P=ROOT/'app/src/main/java/com/xingyu/music'
Q=ROOT/'qa/android-project/app/src/main/java/com/xingyu/music'
main=(P/'MainActivity.java').read_text()
mini=(P/'ui/LightSweepMiniProgressView.java').read_text()
painter=(P/'ui/LightSweepPainter.java').read_text()
seek=(P/'ui/FluidSeekProgressDrawable.java').read_text()
clock=(P/'ui/PlaybackHighlightState.java').read_text()
gradle=(ROOT/'app/build.gradle.kts').read_text()
assert 'versionCode = '+('1331' if ch=='Beta' else '1402') in gradle
assert 'versionName = "140-'+ch.lower()+'"' in gradle
assert 'applicationId = "com.xingyu.music'+('.beta1' if ch=='Beta' else '')+'"' in gradle
assert 'LightSweepMiniProgressView' in main
assert 'Ui.frame(0, Ui.dp(this, 2), Gravity.BOTTOM | Gravity.START)' in main
assert 'prog.leftMargin = Ui.dp(this, 22);' in main
assert 'pp.width = (int) (available *' in main
assert 'miniProgress.setLayoutParams(pp);' in main
assert 'miniProgress.setBackground(' not in main
assert 'setThumb(' not in mini and 'drawPlayhead' not in mini
assert 'draw(canvas,0f,getHeight()*.5f,getWidth(),' in mini
assert 'Math.min(thickness,getHeight()),highlight,now,255,false)' in mini
assert 'PALETTE_PERIOD_MS = 12000L' in painter
assert 'SWEEP_PERIOD_MS = 2071L' in painter
assert 'cleanProgressColors(accent)' in painter
assert 'final float bandX=left-bandWidth+sweepPhase*(width+2f*bandWidth);' in painter
assert 'canvas.clipPath(clipping)' in painter
assert 'state.motionElapsedMs(now)' in seek or 'motionElapsedMs(now)' in painter
assert 'motionElapsedMs(long now)' in clock and 'savedMotionElapsedMs = motionElapsedMs(now)' in clock
assert 'nowSeek.setThumbTintList(ColorStateList.valueOf(nowAccent))' in main
assert 'nowSeek.setThumbTintList(ColorStateList.valueOf(color))' in main
assert 'nowSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener()' in main
assert 'new com.xingyu.music.ui.ThinSeekTrackDrawable(' in main
assert 'renderStarfieldPlayheadTab' not in main
assert 'FlowPlayheadDrawable' not in main
assert 'seek_playhead_style' not in main
for rel in ('MainActivity.java','ui/FluidSeekProgressDrawable.java','ui/LightSweepMiniProgressView.java','ui/LightSweepPainter.java','ui/PlaybackHighlightState.java'):
    assert (P/rel).read_bytes()==(Q/rel).read_bytes(),rel
print(f'PASS V131 {ch}: V129 native thumb and dimensions; B 0.7x + original 2dp mini no head')
