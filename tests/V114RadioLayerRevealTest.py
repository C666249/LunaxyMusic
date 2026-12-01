"""V114 behavior contracts: front leaf reveals static full-bleed queue; legacy app remains isolated."""
from pathlib import Path
p=Path(__file__).resolve().parents[1]
ui=(p/'app/src/main/java/com/xingyu/music/ui/PrivateRadioDeckView.java').read_text()
a=(p/'app/src/main/java/com/xingyu/music/MainActivity.java').read_text()
b=(p/'app/build.gradle.kts').read_text()
cases={
 'fixed background behind player': 'addView(discoveryFace, 0, new FrameLayout.LayoutParams(-1, -1))' in ui,
 'back wall has zero rotation': 'discoveryFace.setRotationY(0f)' in ui,
 'front rotates on left hinge': 'playerFace.setPivotX(0f)' in ui and 'playerFace.setRotationY(89.9f * faceProgress)' in ui,
 'no z-order jump': 'discoveryFace.bringToFront()' not in ui and 'playerFace.bringToFront()' not in ui,
 'opaque face while rotating (legacy options only)': 'transitionMode != MODE_SPACE && transitionMode != MODE_DEEP_CUBE && open && !finished ? VISIBLE : INVISIBLE' in ui and 'rotatingPlayerStars.setVisibility(INVISIBLE)' in ui,
 'idle performance: temporary stars hidden': 'rotatingPlayerStars.setVisibility(INVISIBLE)' in ui,
 'no visible other-face bleed': 'playerFace.setAlpha(1f)' in ui and 'discoveryFace.setAlpha(1f)' in ui,
 'root gradient created': 'privateRadioDiscoveryBackdrop.setBackground(new android.graphics.drawable.GradientDrawable(' in a,
 'background positioned below safe area': a.index('appRoot.addView(privateRadioDiscoveryBackdrop,') < a.index('appRoot.addView(safeLayer,'),
 'activity scoped to radio': 'boolean open = privateRadioFullScreen() && progress > .001f;' in a,
 'system navbar colored only on state changes': 'if ((privateRadioDiscoveryBackdrop.getVisibility() == View.VISIBLE) != open)' in a,
 'private screen closes backdrop': 'if (!full) updatePrivateRadioDiscoveryBackdrop(0f)' in a,
 'no verbose header': 'label("发现队列"' not in ui,
 'no usage block': '向下滑继续发现' not in ui and '点击歌曲即可播放' not in ui,
 'no persistent footer': 'discoveryFooter.setVisibility(busy ? VISIBLE : GONE)' in ui,
 'list takes freed room': 'discovery.addView(discoveryScroll, new LinearLayout.LayoutParams(-1, 0, 1f))' in ui,
 'loading retained': 'discoveryLoadingGlyph.setRunningIndeterminate()' in ui,
 'input zone retained': 'gestureDownX <= getWidth() * .50f' in ui,
 'return flow retained': 'privateRadioDeckView.handleBack()' in a,
 'same recommendation tool': 'PrivateRadioFeedV110.nextBatch(' in a,
 'channel version stable': (('versionCode = 1192' in b if 'versionName = "119-stable"' in b else 'versionCode = 1191' in b) if 'versionName = "119-' in b else ('versionCode = 1172' in b if 'versionName = "117-stable"' in b else 'versionCode = 1171' in b) if (('versionName = "117-' in b or 'versionName = "119-' in b)) else ('versionCode = 1162' in b if 'versionName = "116-stable"' in b else 'versionCode = 1161' in b)),
}
for k,v in cases.items(): assert v,k
print(f'PASS {len(cases)} V114 private-radio front-to-back reveal and full-bleed contracts')
