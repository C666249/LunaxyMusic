from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
ICON = (ROOT / 'app/src/main/java/com/xingyu/music/ui/IconView.java').read_text(encoding='utf-8')
MOTION = (ROOT / 'app/src/main/java/com/xingyu/music/ui/SpringMotion.java').read_text(encoding='utf-8')
MAIN = (ROOT / 'app/src/main/java/com/xingyu/music/MainActivity.java').read_text(encoding='utf-8')

checks = []
def check(name, cond):
    checks.append((name, bool(cond)))

check('play/pause remains a single stateful IconView control',
      'case PLAY:' in ICON and 'case PAUSE:' in ICON and 'drawPlaybackMorph(c, cx, cy, s, playbackMorph);' in ICON)
check('morph begins from current presentation value',
      'ValueAnimator.ofFloat(playbackMorph, target)' in ICON)
check('rapid reversal cancels the previous morph target',
      'if (morphAnimator != null) morphAnimator.cancel();' in ICON)
check('same-target playback snapshots do not restart a running morph',
      'Math.abs(playbackTarget - target) < .001f' in ICON and 'morphAnimator.isRunning()' in ICON)
check('retarget duration scales to remaining geometry distance',
      'SpringMotion.controlMorphDuration(distance)' in ICON and 'controlMorphDuration(float remainingDistance)' in MOTION)
check('state-icon morph uses monotonic control easing',
      'SpringMotion.CONTROL_MORPH' in ICON and 'new PathInterpolator(.18f, .86f, .24f, 1f)' in MOTION)
check('play triangle separates into two persistent material pieces',
      'PLAY_LEFT' in ICON and 'PLAY_RIGHT' in ICON and ICON.count('drawMorphQuad(c, opticalCx, cy, s') == 2)
check('morph geometry is static and does not allocate arrays per animation frame',
      'private static final float[][] PLAY_LEFT' in ICON and 'final float[][] playLeft' not in ICON)
check('full-player transport uses animated playback-state morph',
      'nowPlayIcon.setPlaybackState(s.playing, true);' in MAIN)
check('full-player play/pause accessibility label follows playback state',
      'nowPlayButton.setContentDescription(s.playing ? "暂停" : "播放")' in MAIN)
check('transport business action remains immediate and unchanged',
      'if (playback != null) playback.toggle();' in MAIN)

failed = [name for name, ok in checks if not ok]
if failed:
    print('FAIL:')
    for name in failed:
        print(' -', name)
    raise SystemExit(1)
print(f'PASS: {len(checks)} V92.9.17 player-transport morph regression checks')
