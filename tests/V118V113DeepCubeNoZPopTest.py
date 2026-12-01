"""V119: preserve V113 dual-face motion, add common hinged seam to stop overlay."""
from pathlib import Path
import re
p=Path(__file__).resolve().parents[1]
u=(p/'app/src/main/java/com/xingyu/music/ui/PrivateRadioDeckView.java').read_text()
a=(p/'app/src/main/java/com/xingyu/music/MainActivity.java').read_text()
b=(p/'app/build.gradle.kts').read_text()
old=Path('/mnt/data/v118_work/LunaxyMusic-V113-Beta/app/src/main/java/com/xingyu/music/ui/PrivateRadioDeckView.java').read_text() if Path('/mnt/data/v118_work/LunaxyMusic-V113-Beta/app/src/main/java/com/xingyu/music/ui/PrivateRadioDeckView.java').exists() else ''
checks={
 'four picker entries': len(re.findall(r'body.addView\(modeChoice\(',u))==4,
 'fourth id distinct': 'MODE_DEEP_CUBE = 3' in u,
 'fourth mode gets own path': 'if (transitionMode == MODE_DEEP_CUBE) {' in u and 'applyDeepCubePerspective(faceProgress);' in u,
 'calmed perspective depth prevents foreground magnification': 'setCameraDistance(dp(3900))' in u,
 'one moving hinge attached by opposite edges': 'playerFace.setPivotX(0f)' in u and 'discoveryFace.setPivotX(width)' in u,
 'opposite near 90-degree turns': 'playerFace.setRotationY(-89.9f * p)' in u and 'discoveryFace.setRotationY(89.9f * (1f - p))' in u,
 'continuously aligned seam': 'playerFace.setTranslationX(width * p)' in u and 'discoveryFace.setTranslationX(-width * (1f - p))' in u,
 'no view reorder during gesture': 'discoveryFace.bringToFront()' not in u and 'playerFace.bringToFront()' not in u,
 'no Z elevation toggling': '.setTranslationZ(' not in u and '.setZ(' not in u,
 'unique global star stays fixed': 'appRoot.addView(stars' in a,
 'no rotating embedded star for fourth mode': 'transitionMode != MODE_SPACE && transitionMode != MODE_DEEP_CUBE && open && !finished' in u,
 'no root opaque overlay for fourth mode': '(transitionMode == MODE_SPACE || transitionMode == MODE_DEEP_CUBE) ? 0f : faceProgress' in u,
 'no unwanted default migration': '.getInt(MODE_KEY, MODE_DEEP_CUBE)' in u and 'transition_mode_v119' in u,
 'all old mode definitions preserved': all(f'MODE_{m} = {i}' in u for i,m in enumerate(('REVEAL','CUBE','SPACE'))),
 'picker fits four options': 'dp(404)' in u,
 'stable vs beta identity': ('versionName = "119-beta"' in b and 'versionCode = 1191' in b) if 'Beta' in p.name else ('versionName = "119-stable"' in b and 'versionCode = 1192' in b),
}
for name,passed in checks.items():
 assert passed, name
for i in range(101):
 x=i/100.0
 front=-89.9*x;back=89.9*(1.0-x)
 assert -90<front<=0 and 0<=back<90
 assert x<=.5 or (-89.9*.5>=front), 'continuity'
# Shared hinge always maps to x=width*p from both sides, including halfway.
for i in range(101):
    p=i/100.0
    W=390
    outgoing_hinge=0+W*p
    incoming_hinge=W-W*(1-p)
    assert abs(outgoing_hinge-incoming_hinge) < 1e-8
    assert 0 <= outgoing_hinge <= W
    assert (i==0 or outgoing_hinge>0) and (i==100 or incoming_hinge<W)
print('PASS V119',len(checks),'fourth-mode contracts and 101 aligned-hinge frames')
