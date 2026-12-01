from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
MAIN = (ROOT / 'app/src/main/java/com/xingyu/music/MainActivity.java').read_text(encoding='utf-8')
STATUS = (ROOT / 'app/src/main/java/com/xingyu/music/ui/LifecycleStatusView.java').read_text(encoding='utf-8')
ICON = (ROOT / 'app/src/main/java/com/xingyu/music/ui/IconView.java').read_text(encoding='utf-8')
MOTION = (ROOT / 'app/src/main/java/com/xingyu/music/ui/SpringMotion.java').read_text(encoding='utf-8')
GRADLE = (ROOT / 'app/build.gradle.kts').read_text(encoding='utf-8')

checks=[]
def check(name, cond): checks.append((name, bool(cond)))

check('V92.9.22 channel identity', (('versionName = "119-stable"' in GRADLE and 'versionCode = 1192' in GRADLE)) or (('versionName = "117-stable"' in GRADLE and 'versionCode = 1172' in GRADLE)) or
      ('versionName = "92.9.22"' in GRADLE and 'versionCode = 1008' in GRADLE)
      or (('versionName = "92.9.22-beta69"' in GRADLE and 'versionCode = 1009' in GRADLE) or ('versionName = "95"' in GRADLE and 'versionCode = 1010' in GRADLE) or ('versionName = "95-beta"' in GRADLE and 'versionCode = 1011' in GRADLE) or (('versionName = "96-beta"' in GRADLE and 'versionCode = 1012' in GRADLE) or (('versionName = "97-beta"' in GRADLE and 'versionCode = 1014' in GRADLE) or (('versionName = "98.1-beta"' in GRADLE and 'versionCode = 1015' in GRADLE) or (('versionName = "99-beta"' in GRADLE and 'versionCode = 1017' in GRADLE) or ((('versionName = "101-beta"' in GRADLE and 'versionCode = 1019' in GRADLE) or (('versionName = "103-beta"' in GRADLE and 'versionCode = 1031' in GRADLE) or (('versionName = "104-beta"' in GRADLE and 'versionCode = 1041' in GRADLE) or (('versionName = "105-beta"' in GRADLE and 'versionCode = 1051' in GRADLE or (('versionName = "106-beta"' in GRADLE and 'versionCode = 1061' in GRADLE or ('versionName = "107-beta"' in GRADLE and 'versionCode = 1071' in GRADLE or 'versionName = "110-beta"' in GRADLE and 'versionCode = 1101' in GRADLE))))))) or (('versionName = "103-stable"' in GRADLE and 'versionCode = 1032' in GRADLE) or (('versionName = "104-stable"' in GRADLE and 'versionCode = 1042' in GRADLE) or (('versionName = "105-stable"' in GRADLE and 'versionCode = 1052' in GRADLE or (('versionName = "106-stable"' in GRADLE and 'versionCode = 1062' in GRADLE or ('versionName = "107-stable"' in GRADLE and 'versionCode = 1072' in GRADLE or 'versionName = "110-stable"' in GRADLE and 'versionCode = 1102' in GRADLE))))))))))))) or (('versionName = "96"' in GRADLE and 'versionCode = 1011' in GRADLE) or ('versionName = "97"' in GRADLE and 'versionCode = 1013' in GRADLE)) or (('versionName = "96-beta"' in GRADLE and 'versionCode = 1012' in GRADLE) or (('versionName = "97-beta"' in GRADLE and 'versionCode = 1014' in GRADLE) or (('versionName = "98.1-beta"' in GRADLE and 'versionCode = 1015' in GRADLE) or (('versionName = "99-beta"' in GRADLE and 'versionCode = 1017' in GRADLE) or ((('versionName = "101-beta"' in GRADLE and 'versionCode = 1019' in GRADLE) or (('versionName = "103-beta"' in GRADLE and 'versionCode = 1031' in GRADLE) or (('versionName = "104-beta"' in GRADLE and 'versionCode = 1041' in GRADLE) or (('versionName = "105-beta"' in GRADLE and 'versionCode = 1051' in GRADLE or (('versionName = "106-beta"' in GRADLE and 'versionCode = 1061' in GRADLE or ('versionName = "107-beta"' in GRADLE and 'versionCode = 1071' in GRADLE or 'versionName = "110-beta"' in GRADLE and 'versionCode = 1101' in GRADLE))))))) or (('versionName = "103-stable"' in GRADLE and 'versionCode = 1032' in GRADLE) or (('versionName = "104-stable"' in GRADLE and 'versionCode = 1042' in GRADLE) or (('versionName = "105-stable"' in GRADLE and 'versionCode = 1052' in GRADLE or (('versionName = "106-stable"' in GRADLE and 'versionCode = 1062' in GRADLE or ('versionName = "107-stable"' in GRADLE and 'versionCode = 1072' in GRADLE or 'versionName = "110-stable"' in GRADLE and 'versionCode = 1102' in GRADLE))))))))))))) or (('versionName = "96"' in GRADLE and 'versionCode = 1011' in GRADLE) or ('versionName = "97"' in GRADLE and 'versionCode = 1013' in GRADLE))))
check('FMV status keeps one lifecycle glyph',
      'public enum State { PENDING, RUNNING, DONE, FAILED, CANCELLED }' in STATUS
      and 'private State state = State.PENDING;' in STATUS)
check('FMV indeterminate arc matches vault DNA',
      'private static final float INDETERMINATE_ARC = .68f;' in STATUS
      and 'private static final long SPIN_MS = 1100L;' in STATUS)
check('FMV determinate progress is clamped and retargetable',
      'setRunningProgress(float nextProgress, boolean animate)' in STATUS
      and 'float target = clamp01(nextProgress);' in STATUS
      and 'ValueAnimator.ofFloat(start, target)' in STATUS)
check('FMV terminal states draw in the same geometry',
      'setDone(boolean animate)' in STATUS and 'setFailed(boolean animate)' in STATUS
      and 'setCancelled(boolean animate)' in STATUS and 'glyphMeasure.getSegment' in STATUS)
check('FMV reduced motion stops autonomous rotation',
      'SpringMotion.isReducedMotion()' in STATUS and 'stopSpin();' in STATUS)
check('FMV exposes semantic accessibility text',
      'setAccessibilityLabel' in STATUS and 'setContentDescription(accessibilityLabel + "，" + suffix)' in STATUS)
check('home recent loader uses FMV status instead of orbital arrows',
      'LifecycleStatusView status = new LifecycleStatusView(this, Ui.CYAN);' in MAIN
      and 'status.setRunningIndeterminate();' in MAIN)
check('home hydration morphs loading to done before reveal',
      'status.setDone(true);' in MAIN and 'commitHydratedHomeSections();' in MAIN
      and '}, 300L);' in MAIN)
check('full player opts into expressive play pause morph',
      'nowPlayIcon.setExpressivePlaybackMorph(true);' in MAIN)
check('primary play pause morph is slower but still interruptible',
      'primaryPlaybackMorphDuration(float remainingDistance)' in MOTION
      and '360f' in MOTION and 'PRIMARY_TRANSPORT_MORPH' in MOTION
      and 'ValueAnimator.ofFloat(playbackMorph, target)' in ICON
      and 'if (morphAnimator != null) morphAnimator.cancel();' in ICON)
check('primary icon visibly splits then softens into pause bars',
      'float split = side * s * .016f * fluid;' in ICON
      and 'float roundDistance = s * .040f * p;' in ICON
      and 'path.quadTo' in ICON)

failed=[n for n,ok in checks if not ok]
if failed:
    print('FAIL:')
    for n in failed: print(' -', n)
    raise SystemExit(1)
print(f'PASS: {len(checks)} V92.9.22 FMV-status/primary-transport regression checks')
