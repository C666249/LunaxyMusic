from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
MAIN = (ROOT / 'app/src/main/java/com/xingyu/music/MainActivity.java').read_text(encoding='utf-8')
DOCK = (ROOT / 'app/src/main/java/com/xingyu/music/ui/FluidToolDock.java').read_text(encoding='utf-8')
MOTION = (ROOT / 'app/src/main/java/com/xingyu/music/ui/SpringMotion.java').read_text(encoding='utf-8')

checks = []
def check(name, cond):
    checks.append((name, bool(cond)))

check('tool dock rotates the glyph, not the glass carrier',
      'private final View hubGlyph;' in DOCK and 'hub.setRotation(0f);' in DOCK)
check('tool dock hub performs a full quarter-turn',
      'float target = expand ? sign * 90f : 0f;' in DOCK and 'setHubAngle(start + delta * motion);' in DOCK)
check('hub turn keeps inertial overshoot with exact endpoints',
      'SpringMotion.quarterTurnProgress(t)' in DOCK and 'SpringMotion.quarterTurnDuration(delta)' in DOCK)
check('hub expansion remains reversible from current presentation',
      'ValueAnimator.ofFloat(start, target)' in DOCK and 'animator.cancel()' in DOCK and 'hubTurnAnimator.cancel()' in DOCK)

check('mini-player queue opens directly without extra glyph animation',
      'queue.setOnClickListener(v -> showPlaybackQueue());' in MAIN)
check('queue icon animation helper is intentionally absent after crash simplification',
      'private void animatePlayerQueueTap' not in MAIN)

queue = MAIN[MAIN.find('private void showPlaybackQueue()'):MAIN.find('private int playModeAccent')]
check('playback queue opts into bottom-origin grow presentation',
      'presentFractionModal(card, .50f, true);' in queue)
fraction = MAIN[MAIN.find('private void presentFractionModal(View card, float fraction)'):MAIN.find('private TextView modalButton')]
check('bottom-origin sheet uses a bottom pivot and visible vertical growth',
      (('shell.setPivotY(height);' in fraction and 'final float startScaleY = .79f;' in fraction and 'height * .20f' in fraction)
       or ('startBottomSheetReveal(shell);' in fraction and 'shell.setPivotY(shell.getHeight());' in MAIN)))
check('bottom-origin sheet has explicit multi-stage slow-fast-slow rebound',
      (('SpringMotion.playlistSheetProgress(t)' in fraction and 'SpringMotion.playlistSheetRevealDuration()' in fraction)
       or ('SpringMotion.bottomSheetRevealProgress(t)' in MAIN and 'SpringMotion.bottomSheetRevealDuration()' in MAIN)))
check('ordinary fractional sheets retain a deliberate presentation path',
      (('presentFractionModal(card, fraction, false);' in fraction and 'SpringMotion.SOFT' in fraction and 'SpringMotion.sheetDuration()' in fraction)
       or ('presentFractionModal(card, fraction, true);' in fraction and 'startBottomSheetReveal(shell);' in fraction)))
check('reduced motion does not use the pronounced grow animation',
      (('growFromBottom && !SpringMotion.isReducedMotion()' in fraction)
       or ('if (SpringMotion.isReducedMotion())' in MAIN and 'startBottomSheetReveal' in MAIN)))
check('motion system exposes semantic queue-sheet motion tokens',
      'playlistSheetRevealDuration()' in MOTION and '680L' in MOTION and 'playlistSheetProgress(float input)' in MOTION)

failed = [name for name, ok in checks if not ok]
if failed:
    print('FAIL:')
    for name in failed:
        print(' -', name)
    raise SystemExit(1)
print(f'PASS: {len(checks)} V92.9.18 disclosure/queue motion regression checks')
