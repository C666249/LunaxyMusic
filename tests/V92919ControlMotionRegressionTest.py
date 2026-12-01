from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
MAIN = (ROOT / 'app/src/main/java/com/xingyu/music/MainActivity.java').read_text(encoding='utf-8')
DOCK = (ROOT / 'app/src/main/java/com/xingyu/music/ui/FluidToolDock.java').read_text(encoding='utf-8')
MOTION = (ROOT / 'app/src/main/java/com/xingyu/music/ui/SpringMotion.java').read_text(encoding='utf-8')
ICON = (ROOT / 'app/src/main/java/com/xingyu/music/ui/IconView.java').read_text(encoding='utf-8')
GRADLE = (ROOT / 'app/build.gradle.kts').read_text(encoding='utf-8')

checks = []
def check(name, cond):
    checks.append((name, bool(cond)))

check('V92.9.19+ channel identity', (('versionName = "119-stable"' in GRADLE and 'versionCode = 1192' in GRADLE)) or (('versionName = "117-stable"' in GRADLE and 'versionCode = 1172' in GRADLE)) or
      ('versionName = "92.9.19"' in GRADLE and 'versionCode = 1002' in GRADLE)
      or ('versionName = "92.9.19-beta66"' in GRADLE and 'versionCode = 1003' in GRADLE)
      or ('versionName = "92.9.20"' in GRADLE and 'versionCode = 1004' in GRADLE)
      or ('versionName = "92.9.20-beta67"' in GRADLE and 'versionCode = 1005' in GRADLE)
      or ('versionName = "92.9.21"' in GRADLE and 'versionCode = 1006' in GRADLE)
      or ('versionName = "92.9.21-beta68"' in GRADLE and 'versionCode = 1007' in GRADLE)
      or ('versionName = "92.9.22"' in GRADLE and 'versionCode = 1008' in GRADLE)
      or (('versionName = "92.9.22-beta69"' in GRADLE and 'versionCode = 1009' in GRADLE) or ('versionName = "95"' in GRADLE and 'versionCode = 1010' in GRADLE) or ('versionName = "95-beta"' in GRADLE and 'versionCode = 1011' in GRADLE) or (('versionName = "96-beta"' in GRADLE and 'versionCode = 1012' in GRADLE) or (('versionName = "97-beta"' in GRADLE and 'versionCode = 1014' in GRADLE) or (('versionName = "98.1-beta"' in GRADLE and 'versionCode = 1015' in GRADLE) or (('versionName = "99-beta"' in GRADLE and 'versionCode = 1017' in GRADLE) or ((('versionName = "101-beta"' in GRADLE and 'versionCode = 1019' in GRADLE) or (('versionName = "103-beta"' in GRADLE and 'versionCode = 1031' in GRADLE) or (('versionName = "104-beta"' in GRADLE and 'versionCode = 1041' in GRADLE) or (('versionName = "105-beta"' in GRADLE and 'versionCode = 1051' in GRADLE or (('versionName = "106-beta"' in GRADLE and 'versionCode = 1061' in GRADLE or ('versionName = "107-beta"' in GRADLE and 'versionCode = 1071' in GRADLE or 'versionName = "110-beta"' in GRADLE and 'versionCode = 1101' in GRADLE))))))) or (('versionName = "103-stable"' in GRADLE and 'versionCode = 1032' in GRADLE) or (('versionName = "104-stable"' in GRADLE and 'versionCode = 1042' in GRADLE) or (('versionName = "105-stable"' in GRADLE and 'versionCode = 1052' in GRADLE or (('versionName = "106-stable"' in GRADLE and 'versionCode = 1062' in GRADLE or ('versionName = "107-stable"' in GRADLE and 'versionCode = 1072' in GRADLE or 'versionName = "110-stable"' in GRADLE and 'versionCode = 1102' in GRADLE))))))))))))) or (('versionName = "96"' in GRADLE and 'versionCode = 1011' in GRADLE) or ('versionName = "97"' in GRADLE and 'versionCode = 1013' in GRADLE)) or (('versionName = "96-beta"' in GRADLE and 'versionCode = 1012' in GRADLE) or (('versionName = "97-beta"' in GRADLE and 'versionCode = 1014' in GRADLE) or (('versionName = "98.1-beta"' in GRADLE and 'versionCode = 1015' in GRADLE) or (('versionName = "99-beta"' in GRADLE and 'versionCode = 1017' in GRADLE) or ((('versionName = "101-beta"' in GRADLE and 'versionCode = 1019' in GRADLE) or (('versionName = "103-beta"' in GRADLE and 'versionCode = 1031' in GRADLE) or (('versionName = "104-beta"' in GRADLE and 'versionCode = 1041' in GRADLE) or (('versionName = "105-beta"' in GRADLE and 'versionCode = 1051' in GRADLE or (('versionName = "106-beta"' in GRADLE and 'versionCode = 1061' in GRADLE or ('versionName = "107-beta"' in GRADLE and 'versionCode = 1071' in GRADLE or 'versionName = "110-beta"' in GRADLE and 'versionCode = 1101' in GRADLE))))))) or (('versionName = "103-stable"' in GRADLE and 'versionCode = 1032' in GRADLE) or (('versionName = "104-stable"' in GRADLE and 'versionCode = 1042' in GRADLE) or (('versionName = "105-stable"' in GRADLE and 'versionCode = 1052' in GRADLE or (('versionName = "106-stable"' in GRADLE and 'versionCode = 1062' in GRADLE or ('versionName = "107-stable"' in GRADLE and 'versionCode = 1072' in GRADLE or 'versionName = "110-stable"' in GRADLE and 'versionCode = 1102' in GRADLE))))))))))))) or (('versionName = "96"' in GRADLE and 'versionCode = 1011' in GRADLE) or ('versionName = "97"' in GRADLE and 'versionCode = 1013' in GRADLE))))

check('queue sheet reveal is visibly slower than prior 335ms grow',
      'playlistSheetRevealDuration()' in MOTION and '680L' in MOTION)
check('queue sheet motion explicitly contains rise overshoot undershoot settle phases',
      't < .68f' in MOTION and 't < .84f' in MOTION
      and '1.035f' in MOTION and '.988f' in MOTION)
fraction = MAIN[MAIN.find('private void presentFractionModal(View card, float fraction)'):MAIN.find('private TextView modalButton')]
check('queue sheet owns frame-by-frame slow-fast-slow reveal',
      ('ValueAnimator reveal = ValueAnimator.ofFloat(0f, 1f);' in MAIN
      and (('SpringMotion.playlistSheetProgress(t)' in fraction and 'startScaleY = .79f' in fraction)
           or ('SpringMotion.bottomSheetRevealProgress(t)' in MAIN and 'startBottomSheetReveal(shell);' in fraction))))
check('sheet reveal can be interrupted by direct drag without illegal framework keyed tags',
      'Object revealTag = shell.getTag();' in MAIN and '((ValueAnimator) revealTag).cancel();' in MAIN
      and 'shell.setTag(reveal);' in MAIN and 'android.R.id.custom' not in MAIN)

check('hub rotation has an independent interruptible animation clock',
      'private ValueAnimator hubTurnAnimator;' in DOCK
      and 'hubTurnAnimator.cancel()' in DOCK
      and 'float target = expand ? sign * 90f : 0f;' in DOCK)
check('hub quarter-turn is long enough to see and carries one inertial overshoot',
      'quarterTurnDuration(float remainingDegrees)' in MOTION and '560f * ratio' in MOTION
      and 'quarterTurnProgress(float input)' in MOTION and '1.055f' in MOTION)
check('symmetric GRID glyph exposes intermediate rotation with subtle squash',
      'float between = 1f - Math.abs(quarter * 2f - 1f);' in DOCK
      and '.035f * between' in DOCK)

add_anim = MAIN[MAIN.find('private void animatePlayerAddTap'):MAIN.find('private void animateDesktopLyricTap')]
check('PLUS advances through a visible 90 degree quarter-turn',
      'float target = start + 90f;' in add_anim
      and '.rotation(target + 5f)' in add_anim
      and '.setDuration(390L)' in add_anim
      and '.rotation(target)' in add_anim)
check('playlist detail add buttons use the same quarter-turn feedback',
      MAIN.count('animatePlayerAddTap(add); showAddSongsToPlaylist(p);') >= 2)
check('full-player add-to-playlist keeps business action immediate beside motion',
      'animatePlayerAddTap(addToPlaylist);' in MAIN and 'showAddToPlaylist(song);' in MAIN)

check('favorite fill takes time and retargets from current presentation',
      'favoriteTarget' in ICON and '(favorite ? 430L : 260L)' in ICON
      and 'final float start = favoriteFill;' in ICON)
heart = ICON[ICON.find('case HEART:'):ICON.find('case PLAY:', ICON.find('case HEART:'))]
check('heart becomes solid from center toward edge rather than whole-shape alpha',
      'c.clipPath(path);' in heart and 'c.drawCircle(cx, cy + s * .015f, radius, paint);' in heart
      and '.48f * reveal' in heart)
burst = MAIN[MAIN.find('private void animateHeartBurst'):MAIN.find('private boolean isFavorite')]
check('favorite burst is an eight-direction edge ripple with fast travel and slow fade',
      'final int count = 8;' in burst and 'Math.PI * 2d * i / count' in burst
      and (('final long duration = 760L;' in burst and 'Math.pow(1f - t, 4.2d)' in burst and '(t - .30f) / .70f' in burst)
           or ('final long duration = 900L;' in burst and 't / .48f' in burst and '(t - .52f) / .48f' in burst)))
check('favorite burst honors reduced motion', 'SpringMotion.isReducedMotion()' in burst)
check('row hearts consistently use fill morph and positive burst',
      MAIN.count('setFavoriteState(nowFavorite, true);') >= 3
      and MAIN.count('if (nowFavorite) animateHeartBurst') >= 3)

failed = [name for name, ok in checks if not ok]
if failed:
    print('FAIL:')
    for name in failed:
        print(' -', name)
    raise SystemExit(1)
print(f'PASS: {len(checks)} V92.9.19 control-motion regression checks')
