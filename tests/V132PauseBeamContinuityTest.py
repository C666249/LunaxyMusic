"""V132 only: B light sweep must continue when playback is paused.
All V131 dimensions, thumb, mini strip, audio timing and other animations are locked.
"""
from pathlib import Path
import hashlib
root=Path(__file__).resolve().parents[1]
prod=root/'app/src/main/java/com/xingyu/music'
qa=root/'qa/android-project/app/src/main/java/com/xingyu/music'
base=(root/'tests/baselines')
P=prod/'ui'
painter=(P/'LightSweepPainter.java').read_text()
seek=(P/'FluidSeekProgressDrawable.java').read_text()
mini=(P/'LightSweepMiniProgressView.java').read_text()
state=(P/'PlaybackHighlightState.java').read_text()
main=(prod/'MainActivity.java').read_bytes()
assert 'final long elapsed=state==null ? 0L : state.motionElapsedMs(now);' in painter
assert 'final float colorPhase=SpringMotion.isReducedMotion()? .12f' in painter
assert 'final float sweepPhase=(now % SWEEP_PERIOD_MS)/(float)SWEEP_PERIOD_MS;' in painter
assert 'final float sweepPhase=(elapsed % SWEEP_PERIOD_MS)' not in painter
assert 'SWEEP_PERIOD_MS = 2071L' in painter
assert 'PALETTE_PERIOD_MS = 12000L' in painter
assert 'cleanProgressColors(accent)' in painter
assert 'if(!rendering || !isVisible() || state==null)return;' in seek
assert 'if(!SpringMotion.isReducedMotion() || state.isTransitioning(now))' in seek
assert 'state.isPlaying()' not in seek
assert 'if(rendering && highlight!=null && isShown() && isAttachedToWindow() &&' in mini
assert '(!SpringMotion.isReducedMotion() || highlight.isTransitioning(now))' in mini
assert 'highlight.isPlaying()' not in mini
assert 'thickness=2f*density;' in mini
assert 'draw(canvas,0f,getHeight()*.5f,getWidth(),' in mini
assert 'getLevel()/10000f' in seek
assert 'float half=Math.min(b.height()*.5f,1.8f*density);' in seek
assert 'public long motionElapsedMs(long now)' in state
assert 'playing ? Math.max(0L, now-phaseAt) : 0L' in state
assert 'public float phase(long now)' in state
assert 'nowSeek.setThumbTintList(ColorStateList.valueOf(nowAccent))' in main.decode()
assert 'nowSeek.setProgressDrawable(nativeTrack)' in main.decode()
for name in ('LightSweepPainter','FluidSeekProgressDrawable','LightSweepMiniProgressView'):
    rel='ui/'+name+'.java'
    assert (prod/rel).read_bytes()==(qa/rel).read_bytes()
assert main == (qa/'MainActivity.java').read_bytes()
print('PASS V132: light sweep always flows, static audio progress and V131 geometry unchanged')
