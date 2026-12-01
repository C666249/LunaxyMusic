from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
MAIN = (ROOT / 'app/src/main/java/com/xingyu/music/MainActivity.java').read_text(encoding='utf-8')
MOTION = (ROOT / 'app/src/main/java/com/xingyu/music/ui/SpringMotion.java').read_text(encoding='utf-8')
GRADLE = (ROOT / 'app/build.gradle.kts').read_text(encoding='utf-8')

checks=[]
def check(name, cond): checks.append((name, bool(cond)))

check('V92.9.21+ identity', (('versionName = "119-stable"' in GRADLE and 'versionCode = 1192' in GRADLE)) or (('versionName = "117-stable"' in GRADLE and 'versionCode = 1172' in GRADLE)) or
      ('versionName = "92.9.21"' in GRADLE and 'versionCode = 1006' in GRADLE)
      or ('versionName = "92.9.21-beta68"' in GRADLE and 'versionCode = 1007' in GRADLE)
      or ('versionName = "92.9.22"' in GRADLE and 'versionCode = 1008' in GRADLE)
      or (('versionName = "92.9.22-beta69"' in GRADLE and 'versionCode = 1009' in GRADLE) or ('versionName = "95"' in GRADLE and 'versionCode = 1010' in GRADLE) or ('versionName = "95-beta"' in GRADLE and 'versionCode = 1011' in GRADLE) or (('versionName = "96-beta"' in GRADLE and 'versionCode = 1012' in GRADLE) or (('versionName = "97-beta"' in GRADLE and 'versionCode = 1014' in GRADLE) or (('versionName = "98.1-beta"' in GRADLE and 'versionCode = 1015' in GRADLE) or (('versionName = "99-beta"' in GRADLE and 'versionCode = 1017' in GRADLE) or ((('versionName = "101-beta"' in GRADLE and 'versionCode = 1019' in GRADLE) or (('versionName = "103-beta"' in GRADLE and 'versionCode = 1031' in GRADLE) or (('versionName = "104-beta"' in GRADLE and 'versionCode = 1041' in GRADLE) or (('versionName = "105-beta"' in GRADLE and 'versionCode = 1051' in GRADLE or (('versionName = "106-beta"' in GRADLE and 'versionCode = 1061' in GRADLE or ('versionName = "107-beta"' in GRADLE and 'versionCode = 1071' in GRADLE or 'versionName = "110-beta"' in GRADLE and 'versionCode = 1101' in GRADLE))))))) or (('versionName = "103-stable"' in GRADLE and 'versionCode = 1032' in GRADLE) or (('versionName = "104-stable"' in GRADLE and 'versionCode = 1042' in GRADLE) or (('versionName = "105-stable"' in GRADLE and 'versionCode = 1052' in GRADLE or (('versionName = "106-stable"' in GRADLE and 'versionCode = 1062' in GRADLE or ('versionName = "107-stable"' in GRADLE and 'versionCode = 1072' in GRADLE or 'versionName = "110-stable"' in GRADLE and 'versionCode = 1102' in GRADLE))))))))))))) or (('versionName = "96"' in GRADLE and 'versionCode = 1011' in GRADLE) or ('versionName = "97"' in GRADLE and 'versionCode = 1013' in GRADLE)) or (('versionName = "96-beta"' in GRADLE and 'versionCode = 1012' in GRADLE) or (('versionName = "97-beta"' in GRADLE and 'versionCode = 1014' in GRADLE) or (('versionName = "98.1-beta"' in GRADLE and 'versionCode = 1015' in GRADLE) or (('versionName = "99-beta"' in GRADLE and 'versionCode = 1017' in GRADLE) or ((('versionName = "101-beta"' in GRADLE and 'versionCode = 1019' in GRADLE) or (('versionName = "103-beta"' in GRADLE and 'versionCode = 1031' in GRADLE) or (('versionName = "104-beta"' in GRADLE and 'versionCode = 1041' in GRADLE) or (('versionName = "105-beta"' in GRADLE and 'versionCode = 1051' in GRADLE or (('versionName = "106-beta"' in GRADLE and 'versionCode = 1061' in GRADLE or ('versionName = "107-beta"' in GRADLE and 'versionCode = 1071' in GRADLE or 'versionName = "110-beta"' in GRADLE and 'versionCode = 1101' in GRADLE))))))) or (('versionName = "103-stable"' in GRADLE and 'versionCode = 1032' in GRADLE) or (('versionName = "104-stable"' in GRADLE and 'versionCode = 1042' in GRADLE) or (('versionName = "105-stable"' in GRADLE and 'versionCode = 1052' in GRADLE or (('versionName = "106-stable"' in GRADLE and 'versionCode = 1062' in GRADLE or ('versionName = "107-stable"' in GRADLE and 'versionCode = 1072' in GRADLE or 'versionName = "110-stable"' in GRADLE and 'versionCode = 1102' in GRADLE))))))))))))) or (('versionName = "96"' in GRADLE and 'versionCode = 1011' in GRADLE) or ('versionName = "97"' in GRADLE and 'versionCode = 1013' in GRADLE))))
check('shared bottom sheet reveal exists', 'private void startBottomSheetReveal(FrameLayout shell)' in MAIN)
check('compact bottom sheets use shared reveal', 'private void presentModal(View card)' in MAIN and 'startBottomSheetReveal(shell);' in MAIN[MAIN.find('private void presentModal'):MAIN.find('private void presentFractionModal')])
fraction = MAIN[MAIN.find('private void presentFractionModal(View card, float fraction)'):MAIN.find('private TextView modalButton')]
check('fractional bottom sheets use shared reveal', 'startBottomSheetReveal(shell);' in fraction)
check('sheet reveal is visible but tighter than queue-only V92.9.20', 'bottomSheetRevealDuration()' in MOTION and '620L' in MOTION and '1.018f' in MOTION and '.995f' in MOTION)
check('sheet reveal remains drag interruptible', 'shell.setTag(null);' in MAIN and '((ValueAnimator) revealTag).cancel();' in MAIN)
check('framework keyed tag crash path remains absent', 'android.R.id.custom' not in MAIN)

burst = MAIN[MAIN.find('private void animateHeartBurst'):MAIN.find('private boolean isFavorite')]
check('heart ripple is drawn on a full-screen top layer', 'View rippleLayer = new View(this)' in burst and 'Ui.frame(-1, -1, Gravity.FILL)' in burst and 'rippleLayer.bringToFront();' in burst)
check('heart ripple has exactly eight fixed directions', 'final int count = 8;' in burst and 'Math.PI * 2d * i / count' in burst)
check('heart ripple visibly moves then fades', 'final long duration = 900L;' in burst and 't / .48f' in burst and '(t - .52f) / .48f' in burst and 'travel * move' in burst)
check('heart ripple is not clipped into tiny child views', 'appRoot.addView(dot' not in burst and 'canvas.drawCircle' in burst)
check('reduced motion remains respected', 'SpringMotion.isReducedMotion()' in burst)

failed=[n for n,ok in checks if not ok]
if failed:
    print('FAIL:')
    for n in failed: print(' -', n)
    raise SystemExit(1)
print(f'PASS: {len(checks)} V92.9.21 unified-sheet/heart-ripple regression checks')
