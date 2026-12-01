from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
MAIN = (ROOT / 'app/src/main/java/com/xingyu/music/MainActivity.java').read_text(encoding='utf-8')
MOTION = (ROOT / 'app/src/main/java/com/xingyu/music/ui/SpringMotion.java').read_text(encoding='utf-8')
ICON = (ROOT / 'app/src/main/java/com/xingyu/music/ui/IconView.java').read_text(encoding='utf-8')
GRADLE = (ROOT / 'app/build.gradle.kts').read_text(encoding='utf-8')

checks = []
def check(name, cond):
    checks.append((name, bool(cond)))

check('V92.9.20+ channel identity', (('versionName = "119-stable"' in GRADLE and 'versionCode = 1192' in GRADLE)) or (('versionName = "117-stable"' in GRADLE and 'versionCode = 1172' in GRADLE)) or
      ('versionName = "92.9.20"' in GRADLE and 'versionCode = 1004' in GRADLE)
      or ('versionName = "92.9.20-beta67"' in GRADLE and 'versionCode = 1005' in GRADLE)
      or ('versionName = "92.9.21"' in GRADLE and 'versionCode = 1006' in GRADLE)
      or ('versionName = "92.9.21-beta68"' in GRADLE and 'versionCode = 1007' in GRADLE)
      or ('versionName = "92.9.22"' in GRADLE and 'versionCode = 1008' in GRADLE)
      or (('versionName = "92.9.22-beta69"' in GRADLE and 'versionCode = 1009' in GRADLE) or ('versionName = "95"' in GRADLE and 'versionCode = 1010' in GRADLE) or ('versionName = "95-beta"' in GRADLE and 'versionCode = 1011' in GRADLE) or (('versionName = "96-beta"' in GRADLE and 'versionCode = 1012' in GRADLE) or (('versionName = "97-beta"' in GRADLE and 'versionCode = 1014' in GRADLE) or (('versionName = "98.1-beta"' in GRADLE and 'versionCode = 1015' in GRADLE) or (('versionName = "99-beta"' in GRADLE and 'versionCode = 1017' in GRADLE) or ((('versionName = "101-beta"' in GRADLE and 'versionCode = 1019' in GRADLE) or (('versionName = "103-beta"' in GRADLE and 'versionCode = 1031' in GRADLE) or (('versionName = "104-beta"' in GRADLE and 'versionCode = 1041' in GRADLE) or (('versionName = "105-beta"' in GRADLE and 'versionCode = 1051' in GRADLE or (('versionName = "106-beta"' in GRADLE and 'versionCode = 1061' in GRADLE or ('versionName = "107-beta"' in GRADLE and 'versionCode = 1071' in GRADLE or 'versionName = "110-beta"' in GRADLE and 'versionCode = 1101' in GRADLE))))))) or (('versionName = "103-stable"' in GRADLE and 'versionCode = 1032' in GRADLE) or (('versionName = "104-stable"' in GRADLE and 'versionCode = 1042' in GRADLE) or (('versionName = "105-stable"' in GRADLE and 'versionCode = 1052' in GRADLE or (('versionName = "106-stable"' in GRADLE and 'versionCode = 1062' in GRADLE or ('versionName = "107-stable"' in GRADLE and 'versionCode = 1072' in GRADLE or 'versionName = "110-stable"' in GRADLE and 'versionCode = 1102' in GRADLE))))))))))))) or (('versionName = "96"' in GRADLE and 'versionCode = 1011' in GRADLE) or ('versionName = "97"' in GRADLE and 'versionCode = 1013' in GRADLE)) or (('versionName = "96-beta"' in GRADLE and 'versionCode = 1012' in GRADLE) or (('versionName = "97-beta"' in GRADLE and 'versionCode = 1014' in GRADLE) or (('versionName = "98.1-beta"' in GRADLE and 'versionCode = 1015' in GRADLE) or (('versionName = "99-beta"' in GRADLE and 'versionCode = 1017' in GRADLE) or ((('versionName = "101-beta"' in GRADLE and 'versionCode = 1019' in GRADLE) or (('versionName = "103-beta"' in GRADLE and 'versionCode = 1031' in GRADLE) or (('versionName = "104-beta"' in GRADLE and 'versionCode = 1041' in GRADLE) or (('versionName = "105-beta"' in GRADLE and 'versionCode = 1051' in GRADLE or (('versionName = "106-beta"' in GRADLE and 'versionCode = 1061' in GRADLE or ('versionName = "107-beta"' in GRADLE and 'versionCode = 1071' in GRADLE or 'versionName = "110-beta"' in GRADLE and 'versionCode = 1101' in GRADLE))))))) or (('versionName = "103-stable"' in GRADLE and 'versionCode = 1032' in GRADLE) or (('versionName = "104-stable"' in GRADLE and 'versionCode = 1042' in GRADLE) or (('versionName = "105-stable"' in GRADLE and 'versionCode = 1052' in GRADLE or (('versionName = "106-stable"' in GRADLE and 'versionCode = 1062' in GRADLE or ('versionName = "107-stable"' in GRADLE and 'versionCode = 1072' in GRADLE or 'versionName = "110-stable"' in GRADLE and 'versionCode = 1102' in GRADLE))))))))))))) or (('versionName = "96"' in GRADLE and 'versionCode = 1011' in GRADLE) or ('versionName = "97"' in GRADLE and 'versionCode = 1013' in GRADLE))))

check('framework keyed tag crash path is gone', 'android.R.id.custom' not in MAIN)
check('queue reveal animator uses the shell ordinary tag safely',
      'Object revealTag = shell.getTag();' in MAIN
      and 'shell.setTag(reveal);' in MAIN
      and 'if (shell.getTag() == reveal) shell.setTag(null);' in MAIN)
check('direct drag still cancels queue reveal immediately',
      '((ValueAnimator) revealTag).cancel();' in MAIN)

check('mini-player queue icon has no extra click animation',
      'queue.setOnClickListener(v -> showPlaybackQueue());' in MAIN)
check('full-player queue icon has no extra click animation',
      'queueButton.setOnClickListener(v -> showPlaybackQueue());' in MAIN)
check('obsolete queue icon animation helper is removed',
      'private void animatePlayerQueueTap' not in MAIN)

queue = MAIN[MAIN.find('private void showPlaybackQueue()'):MAIN.find('private int playModeAccent')]
fraction = MAIN[MAIN.find('private void presentFractionModal(View card, float fraction)'):MAIN.find('private TextView modalButton')]
check('queue keeps bottom-origin growth presentation', 'presentFractionModal(card, .50f, true);' in queue)
check('queue reveal remains slow-fast-slow with visible settle',
      (('playlistSheetRevealDuration()' in MOTION and '680L' in MOTION
        and 'SpringMotion.playlistSheetProgress(t)' in fraction)
       or ('bottomSheetRevealDuration()' in MOTION and '620L' in MOTION
           and 'SpringMotion.bottomSheetRevealProgress(t)' in MAIN
           and '1.018f' in MOTION and '.995f' in MOTION)))

burst = MAIN[MAIN.find('private void animateHeartBurst'):MAIN.find('private boolean isFavorite')]
check('favorite effect has exactly eight compass particles',
      'final int count = 8;' in burst
      and 'double angle = -Math.PI / 2d + Math.PI * 2d * i / count;' in burst
      and 'edgeJitter' not in burst and 'tangentX' not in burst)
check('particles visibly propagate before their long fade',
      (('final long duration = 760L;' in burst and 'Math.pow(1f - t, 4.2d)' in burst and '(t - .30f) / .70f' in burst)
       or ('final long duration = 900L;' in burst and 't / .48f' in burst and '(t - .52f) / .48f' in burst
           and 'Ui.dp(this, 34f)' in burst and 'rippleLayer.bringToFront();' in burst)))
check('heart fill still grows from inside toward edge',
      'c.clipPath(path);' in ICON and 'c.drawCircle(cx, cy + s * .015f, radius, paint);' in ICON)
check('favorite ripple still honors reduced motion', 'SpringMotion.isReducedMotion()' in burst)

failed = [name for name, ok in checks if not ok]
if failed:
    print('FAIL:')
    for name in failed:
        print(' -', name)
    raise SystemExit(1)
print(f'PASS: {len(checks)} V92.9.20 queue-crash/favorite-ripple regression checks')
