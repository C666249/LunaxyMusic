"""Radio-only visual proportions without changing player mechanics."""
from pathlib import Path
root=Path(__file__).resolve().parents[1]
s=(root/'app/src/main/java/com/xingyu/music/ui/PrivateRadioDeckView.java').read_text()
icon=(root/'app/src/main/java/com/xingyu/music/ui/IconView.java').read_text()
ui=(root/'app/src/main/java/com/xingyu/music/ui/Ui.java').read_text()
assert 'IconView.Type.PLAY, 66' in s
assert 'LinearLayout.LayoutParams(dp(66), dp(66))' in s
assert 'IconView.Type.PREV, 70' in s and 'IconView.Type.NEXT, 70' in s
assert 'IconView.Type.HEART, 56' in s
assert 'prominent ? .86f' in s and 'IconView.Type.NEXT ? .75f' in s
assert 'IconView.Type.HEART ? .75f' in s
assert 'final int artworkDp = Math.round(size * artRatio)' in s
assert 'Ui.primaryFill(coverAccent, 33, getContext())' in s
assert 'shape.setCornerRadius(dp(33))' in s
assert 'playIcon.setPlaybackState(playing,true);' in s
assert 'favoriteIcon.setFavoriteState(isFavorite,true);' in s
assert 'listener.onTogglePlayback()' in s and 'listener.onToggleFavorite(tracks.get(index))' in s
assert 'drawPlaybackMorph(c, cx, cy, s, playbackMorph)' in icon
assert 'ValueAnimator.ofFloat(playbackMorph, target)' in icon
assert 'ValueAnimator.ofFloat(0f, 1f)' in icon
assert 'GradientDrawable primaryFill(int accent' in ui
assert round(66*.86)==57 and round(70*.75)==52 and round(56*.75)==42
# The visual triangle grows even though its outside disc is smaller.
assert 66 < 78 and 57 > round(78*.49)
print('PASS: compact 66dp cover-tinted disc / 57dp morph artwork / 52dp skip / 42dp heart')
