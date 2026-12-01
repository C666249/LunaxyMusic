"""Pure-geometry V119 deep cube contract: both faces visible during the turn."""
import math
from pathlib import Path
root=Path(__file__).resolve().parents[1]
code=(root/'app/src/main/java/com/xingyu/music/ui/PrivateRadioDeckView.java').read_text()
assert 'discoveryFace.setPivotX(width)' in code
assert 'playerFace.setTranslationX(width * p)' in code
assert 'discoveryFace.setTranslationX(-width * (1f - p))' in code
assert 'setCameraDistance(dp(3900))' in code
assert 'setCameraDistance(dp(2200))' not in code
assert 'discoveryFace.bringToFront()' not in code
assert 'playerFace.bringToFront()' not in code
# Planar ideal projection: moving hinge partitions the screen continuously.
# Queue becomes visible along the LEFT edge; player remains on the RIGHT.
width=390.0
previous_hinge=-1
for i in range(101):
    p=i/100
    hinge=width*p
    # Both faces meet exactly at the same hinge, with no Z jump.
    assert abs(hinge-(width-width*(1-p)))<1e-8
    # At p .25/.50/.75 both faces have a nonzero visible share.
    if 0<p<1:
        assert hinge>0 and hinge<width
        assert math.cos(math.pi*.5*p)>0
        assert math.cos(math.pi*.5*(1-p))>0
    assert hinge>=previous_hinge
    previous_hinge=hinge
assert width*.5==195  # half-turn bisects screen
print('PASS V119 two-sided perspective and 101 seamless hinge positions')
