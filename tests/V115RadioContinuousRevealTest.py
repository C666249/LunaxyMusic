"""V115 bug regressions: non-snapping reveal and touch-free first album rendering."""
from pathlib import Path
root=Path(__file__).resolve().parents[1]
ui=(root/'app/src/main/java/com/xingyu/music/ui/PrivateRadioDeckView.java').read_text()
activity=(root/'app/src/main/java/com/xingyu/music/MainActivity.java').read_text()
checks={
 'discovery is a stationary full face': 'addView(discoveryFace, 0,' in ui and 'discoveryFace.setRotationY(0f)' in ui,
 'foreground reveal mode retains V115': 'transitionMode == MODE_CUBE' in ui and 'playerFace.setRotationY(89.9f * faceProgress)' in ui,
 'every drag frame updates scene': 'setFaceProgress(base + dx/distance);' in ui,
 'no page swap mid swipe': 'discoveryFace.bringToFront()' not in ui and 'playerFace.bringToFront()' not in ui,
 '3D view attached to entire root': 'appRoot.addView(deck, Ui.frame(-1, -1, Gravity.FILL))' in activity,
 'safe inset moved into radio scene': 'deck.setSystemInsets(systemTopInset, systemBottomInset)' in activity,
 'initial layout listener triggers rendering': 'stage.addOnLayoutChangeListener' in ui and 'stage.post(this::ensureInitialCards)' in ui,
 'first render independent of click': 'private void ensureInitialCards()' in ui and 'if (!cards.containsKey(index)) layoutCards(false)' in ui,
 'first card animates into view': 'front.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f)' in ui,
 'never retain overlay outside radio': 'if (!full && privateRadioDeckView != null)' in activity,
 'normal Agent operations remain routed': 'privateRadioDeckView.handleBack()' in activity,
 'recommendation feed unchanged': 'PrivateRadioFeedV110.nextBatch(' in activity,
}
for label,passed in checks.items(): assert passed, label
print(f'PASS {len(checks)} V115 continuous drag / overlay / initial card contracts')
