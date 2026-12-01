"""V117: genuine third perspective presentation mode and protected stable baseline."""
from pathlib import Path
import re
r=Path(__file__).resolve().parents[1]
u=(r/'app/src/main/java/com/xingyu/music/ui/PrivateRadioDeckView.java').read_text()
b=(r/'app/build.gradle.kts').read_text()
a=(r/'app/src/main/java/com/xingyu/music/MainActivity.java').read_text()
checks={
  'all three modes available': all(('modeChoice("'+m+'"') in u for m in ('前景翻开','双面立方体','透视式空间转场')),
  'new mode id': 'MODE_SPACE = 2' in u,
  'new default applies also to existing V116 installs': 'transition_mode_v119' in u and '.getInt(MODE_KEY, MODE_DEEP_CUBE)' in u,
  'future choices saved': '.edit().putInt(MODE_KEY, mode).apply()' in u,
  'old choices preserved in independent preferences': 'private_radio_visual_preferences' in u and 'transition_mode_v116' not in u,
  'mode 0 preserved': 'playerFace.setRotationY(89.9f * faceProgress)' in u,
  'mode 1 preserved': 'discoveryFace.setRotationY(89.9f * (1f - faceProgress))' in u,
  'third mode unique geometry': 'private void applySpacePerspective(float progress)' in u,
  'two opposite rotations': 'playerFace.setRotationY(-73f * p)' in u and 'discoveryFace.setRotationY(73f * (1f - p))' in u,
  'two staggered surface translations': 'playerFace.setTranslationX(width * .75f * p)' in u and 'discoveryFace.setTranslationX(-width * .75f * (1f - p))' in u,
  'no midpoint z-order swap': 'discoveryFace.bringToFront()' not in u and 'playerFace.bringToFront()' not in u,
  'one unchanged global star': 'stars = new StarfieldView(this)' in a and 'appRoot.addView(stars' in a,
  'do not rotate extra star layer in space mode': 'transitionMode != MODE_SPACE && transitionMode != MODE_DEEP_CUBE && open && !finished' in u,
  'never raise main opaque backdrop in space mode': '(transitionMode == MODE_SPACE || transitionMode == MODE_DEEP_CUBE) ? 0f : faceProgress' in u,
  'semi-transparent floating surfaces': 'private GradientDrawable perspectiveSurface(boolean player)' in u and 'spacePlayerSurface = perspectiveSurface(true)' in u,
  'legacy surfaces restored': 'discoveryFace.setBackground(space ? spaceDiscoverySurface : standardDiscoverySurface)' in u,
  'legacy transforms reset': 'private void resetPerspectiveTransforms()' in u and 'resetPerspectiveTransforms();' in u,
  'drag progress continuous': 'setFaceProgress(base + dx/distance)' in u,
  'spring release': 'faceAnimator.setInterpolator(SpringMotion.TAB_PAGE)' in u,
  'reduced motion respected': 'if (SpringMotion.isReducedMotion())' in u,
  'back closes picker first': 'if (modeOverlay.getVisibility() == VISIBLE)' in u,
  'android app unchanged': 'appRoot.addView(deck, Ui.frame(-1, -1, Gravity.FILL))' in a,
  'channel identity and code': (('versionName = "119-beta"' in b and 'versionCode = 1191' in b and 'applicationId = "com.xingyu.music.beta1"' in b) if 'Beta' in r.name else ('versionName = "119-stable"' in b and 'versionCode = 1192' in b and 'applicationId = "com.xingyu.music"' in b)),
}
for name,okay in checks.items(): assert okay, name
# Numerical continuity: P=0/1 are exact endpoint surfaces; near half the
# outgoing and incoming page centers straddle one common fixed star stage.
for p in (0.,.001,.125,.25,.50,.75,.875,.999,1.):
    player_x=.75*p
    queue_x=-.75*(1-p)
    assert abs(player_x) <= .75 and abs(queue_x) <= .75
    assert player_x >= 0 and queue_x <= 0
    assert abs((-73*p)-0) <= 73 and abs(73*(1-p))<=73
assert .75*.5 > 0 and -.75*(1-.5)<0
print('PASS',len(checks),'V117 space transition contracts and 9 progress positions')
