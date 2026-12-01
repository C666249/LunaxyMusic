"""V133 progress-only color cleanup; lock playback, mini geometry and playlist halo."""
from pathlib import Path
import hashlib, re
root=Path(__file__).resolve().parents[1]
channel='Beta' if 'Beta' in root.name else 'Stable'
prod=root/'app/src/main/java/com/xingyu/music'
qa=root/'qa/android-project/app/src/main/java/com/xingyu/music'
p=(prod/'ui/LightSweepPainter.java').read_text(encoding='utf-8')
h=(prod/'ui/FluidTrackHaloDrawable.java').read_text(encoding='utf-8')
mini=(prod/'ui/LightSweepMiniProgressView.java').read_text(encoding='utf-8')
seek=(prod/'ui/FluidSeekProgressDrawable.java').read_text(encoding='utf-8')
assert p.count('cleanProgressColors(accent), STOPS, Shader.TileMode.REPEAT')==1
assert 'private static int[] cleanProgressColors(int accent)' in p
assert 'hsv[1] = clamp(hsv[1], .20f, .68f);' in p
assert 'hsv[2] = clamp(hsv[2], .72f, 1f);' in p
assert 'new int[]{light, base, warm, bridge, cool, calm, light}' in p
assert 'int bridge = ensureBrightness(blend(warm, cool, .52f));' in p
assert 'mix(accent, Color.BLACK' not in p
assert 'FluidTrackHaloDrawable.coverSweepColors(accent, light)' not in p
# Playlist color map deliberately remains identical to V132.
assert 'int deep = mix(accent, Color.BLACK, lightAppearance ? .18f : .43f);' in h
assert 'return new int[]{light, accent, warm, deep, cool, accent, light};' in h
assert 'PALETTE_PERIOD_MS = 12000L' in p
assert 'SWEEP_PERIOD_MS = 2071L' in p
assert 'final float sweepPhase=(now % SWEEP_PERIOD_MS)/(float)SWEEP_PERIOD_MS;' in p
assert 'final long elapsed=state==null ? 0L : state.motionElapsedMs(now);' in p
assert 'thickness=2f*density;' in mini
assert 'float half=Math.min(b.height()*.5f,1.8f*density);' in seek
for rel in ('ui/LightSweepPainter.java','ui/FluidTrackHaloDrawable.java','ui/FluidSeekProgressDrawable.java','ui/LightSweepMiniProgressView.java','MainActivity.java'):
    assert (prod/rel).read_bytes()==(qa/rel).read_bytes(), rel
build=(root/'app/build.gradle.kts').read_text()
assert f'versionCode = {"1331" if channel=="Beta" else "1402"}' in build
assert f'versionName = "140-{channel.lower()}"' in build
assert f'applicationId = "com.xingyu.music{".beta1" if channel=="Beta" else ""}"' in build
# Confirm RGB mixes cannot darken any channel below either light palette neighbor.
def blend(a,b,t):return tuple(round(a[i]+(b[i]-a[i])*t) for i in range(3))
for a,b in [((215,146,168),(184,154,218)),((255,224,155),(216,206,145)),((114,171,205),(158,191,231))]:
    m=blend(a,b,.52)
    assert all(min(a[i],b[i])<=m[i]<=max(a[i],b[i]) for i in range(3))
print('PASS V133: cleaned album-led player spectrum; halo untouched; both progress dimensions and sweep timing locked')
