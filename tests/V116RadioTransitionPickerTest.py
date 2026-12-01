"""V116 source contracts: twin controls, selectable real 3D modes, no runtime drift."""
from pathlib import Path
root=Path(__file__).resolve().parents[1]
ui=(root/'app/src/main/java/com/xingyu/music/ui/PrivateRadioDeckView.java').read_text()
b=(root/'app/build.gradle.kts').read_text()
cs={
    'selector exists only in player heart row': 'modeButton = iconControl(c, IconView.Type.LAYERS, 50' in ui and 'favorRow.addView(modeButton' in ui and 'favorRow.addView(favoriteButton' in ui,
    'selector mirrors heart dimensions': 'dp(54), dp(56), Gravity.START | Gravity.CENTER_VERTICAL' in ui and 'dp(56), dp(56), Gravity.END | Gravity.CENTER_VERTICAL' in ui,
    'no selector within queue header': 'discoveryHeader.addView(modeButton' not in ui,
    'compact bottom sheet': 'modeSheet = new FrameLayout(c)' in ui and 'Gravity.BOTTOM' in ui,
    'sheet opens from selector': 'modeButton.setOnClickListener(v -> showModePicker());' in ui,
    'sheet animations reused': 'SpringMotion.bottomSheetRevealProgress(t)' in ui and 'SpringMotion.sheetDuration()' in ui,
    'two options': 'modeChoice("前景翻开"' in ui and 'modeChoice("双面立方体"' in ui,
    'persistent transition choice': 'getSharedPreferences(MODE_PREFS, Context.MODE_PRIVATE)' in ui and '.edit().putInt(MODE_KEY, mode).apply()' in ui,
    'real V113 quarter-turn restored': 'discoveryFace.setRotationY(89.9f * (1f - faceProgress))' in ui and 'playerFace.setRotationY(-89.9f * faceProgress)' in ui,
    'real V115 foreground reveal available': 'discoveryFace.setRotationY(0f)' in ui and 'playerFace.setRotationY(89.9f * faceProgress)' in ui,
    'no abrupt layer swap': 'discoveryFace.bringToFront()' not in ui and 'playerFace.bringToFront()' not in ui,
    'system back closes sheet first': 'if (modeOverlay.getVisibility() == VISIBLE)' in ui and 'hideModePicker();' in ui,
    'gestures suspended during picker': 'if (modeOverlay.getVisibility() == VISIBLE) return super.dispatchTouchEvent(ev);' in ui,
    'continued live gesture updates': 'setFaceProgress(base + dx/distance);' in ui,
    'no new Agent UI dependencies': 'AgentRuntime' not in ui,
    'exported APK uses new name': 'LunaxyMusic-V119-' in b and 'LunaxyMusic-V113-' not in b,
}
for label, ok in cs.items():
    assert ok, label
print('PASS', len(cs), 'V116 picker, 3D transition, safety and version contracts')
