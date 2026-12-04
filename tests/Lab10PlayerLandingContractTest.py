from pathlib import Path

root = Path(__file__).resolve().parents[1] / 'app/src/main/java/com/xingyu/music'
main = (root / 'MainActivity.java').read_text(encoding='utf-8')
surface = (root / 'ui/PlayerSurfaceMorphView.java').read_text(encoding='utf-8')
ui = (root / 'ui/Ui.java').read_text(encoding='utf-8')
reverse = main.split('private void animatePlayerClose(Bitmap artwork)', 1)[1].split('private void finishPlayerClose()', 1)[0]

assert 'surface.holdGlassThroughLanding()' in reverse
assert 'int opacity = holdAtMini ? 255' in surface
assert reverse.index('surface.setProgress(0f)') < reverse.index('surface.postOnAnimation')
assert reverse.index('surface.postOnAnimation') < reverse.index('surface.animate().alpha(0f)')
assert 'PLAYER_OPEN_DURATION_DEFAULT_MS = 770' in main
assert 'Math.round(duration * 2f / 3f)' in main
assert 'b.setBackgroundColor(Color.TRANSPARENT)' in ui
assert 'FrostedGlassDrawable' not in ui
print('Lab 10 landing handoff, timing and original song surfaces verified.')
