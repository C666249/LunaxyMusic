from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
MAIN = (ROOT / 'app/src/main/java/com/xingyu/music/MainActivity.java').read_text(encoding='utf-8')
GRADLE = (ROOT / 'app/build.gradle.kts').read_text(encoding='utf-8')

checks = []
def check(name, cond): checks.append((name, bool(cond)))

check('92.9.16+ channel identity', (('versionName = "119-stable"' in GRADLE and 'versionCode = 1192' in GRADLE)) or (('versionName = "117-stable"' in GRADLE and 'versionCode = 1172' in GRADLE)) or ('versionName = "92.9.16"' in GRADLE and 'versionCode = 997' in GRADLE) or ('versionName = "92.9.17"' in GRADLE and 'versionCode = 998' in GRADLE) or ('versionName = "92.9.17-beta64"' in GRADLE and 'versionCode = 999' in GRADLE) or ('versionName = "92.9.18"' in GRADLE and 'versionCode = 1000' in GRADLE) or ('versionName = "92.9.18-beta65"' in GRADLE and 'versionCode = 1001' in GRADLE) or ('versionName = "92.9.19"' in GRADLE and 'versionCode = 1002' in GRADLE) or ('versionName = "92.9.19-beta66"' in GRADLE and 'versionCode = 1003' in GRADLE) or ('versionName = "92.9.20"' in GRADLE and 'versionCode = 1004' in GRADLE) or ('versionName = "92.9.20-beta67"' in GRADLE and 'versionCode = 1005' in GRADLE) or ('versionName = "92.9.21"' in GRADLE and 'versionCode = 1006' in GRADLE) or ('versionName = "92.9.21-beta68"' in GRADLE and 'versionCode = 1007' in GRADLE) or ('versionName = "92.9.22"' in GRADLE and 'versionCode = 1008' in GRADLE) or (('versionName = "92.9.22-beta69"' in GRADLE and 'versionCode = 1009' in GRADLE) or ('versionName = "95"' in GRADLE and 'versionCode = 1010' in GRADLE) or ('versionName = "95-beta"' in GRADLE and 'versionCode = 1011' in GRADLE) or (('versionName = "96-beta"' in GRADLE and 'versionCode = 1012' in GRADLE) or (('versionName = "97-beta"' in GRADLE and 'versionCode = 1014' in GRADLE) or (('versionName = "98.1-beta"' in GRADLE and 'versionCode = 1015' in GRADLE) or (('versionName = "99-beta"' in GRADLE and 'versionCode = 1017' in GRADLE) or ((('versionName = "101-beta"' in GRADLE and 'versionCode = 1019' in GRADLE) or (('versionName = "103-beta"' in GRADLE and 'versionCode = 1031' in GRADLE) or (('versionName = "104-beta"' in GRADLE and 'versionCode = 1041' in GRADLE) or (('versionName = "105-beta"' in GRADLE and 'versionCode = 1051' in GRADLE or (('versionName = "106-beta"' in GRADLE and 'versionCode = 1061' in GRADLE or ('versionName = "107-beta"' in GRADLE and 'versionCode = 1071' in GRADLE or 'versionName = "110-beta"' in GRADLE and 'versionCode = 1101' in GRADLE))))))) or (('versionName = "103-stable"' in GRADLE and 'versionCode = 1032' in GRADLE) or (('versionName = "104-stable"' in GRADLE and 'versionCode = 1042' in GRADLE) or (('versionName = "105-stable"' in GRADLE and 'versionCode = 1052' in GRADLE or (('versionName = "106-stable"' in GRADLE and 'versionCode = 1062' in GRADLE or ('versionName = "107-stable"' in GRADLE and 'versionCode = 1072' in GRADLE or 'versionName = "110-stable"' in GRADLE and 'versionCode = 1102' in GRADLE))))))))))))) or (('versionName = "96"' in GRADLE and 'versionCode = 1011' in GRADLE) or ('versionName = "97"' in GRADLE and 'versionCode = 1013' in GRADLE)) or (('versionName = "96-beta"' in GRADLE and 'versionCode = 1012' in GRADLE) or (('versionName = "97-beta"' in GRADLE and 'versionCode = 1014' in GRADLE) or (('versionName = "98.1-beta"' in GRADLE and 'versionCode = 1015' in GRADLE) or (('versionName = "99-beta"' in GRADLE and 'versionCode = 1017' in GRADLE) or ((('versionName = "101-beta"' in GRADLE and 'versionCode = 1019' in GRADLE) or (('versionName = "103-beta"' in GRADLE and 'versionCode = 1031' in GRADLE) or (('versionName = "104-beta"' in GRADLE and 'versionCode = 1041' in GRADLE) or (('versionName = "105-beta"' in GRADLE and 'versionCode = 1051' in GRADLE or (('versionName = "106-beta"' in GRADLE and 'versionCode = 1061' in GRADLE or ('versionName = "107-beta"' in GRADLE and 'versionCode = 1071' in GRADLE or 'versionName = "110-beta"' in GRADLE and 'versionCode = 1101' in GRADLE))))))) or (('versionName = "103-stable"' in GRADLE and 'versionCode = 1032' in GRADLE) or (('versionName = "104-stable"' in GRADLE and 'versionCode = 1042' in GRADLE) or (('versionName = "105-stable"' in GRADLE and 'versionCode = 1052' in GRADLE or (('versionName = "106-stable"' in GRADLE and 'versionCode = 1062' in GRADLE or ('versionName = "107-stable"' in GRADLE and 'versionCode = 1072' in GRADLE or 'versionName = "110-stable"' in GRADLE and 'versionCode = 1102' in GRADLE))))))))))))) or (('versionName = "96"' in GRADLE and 'versionCode = 1011' in GRADLE) or ('versionName = "97"' in GRADLE and 'versionCode = 1013' in GRADLE))))
check('recent bootstrap keeps a text-free centered lifecycle loader',
      'startupRecentLoadingCard()' in MAIN
      and ('new FluidLoadingIconView(this, Ui.CYAN)' in MAIN or 'new LifecycleStatusView(this, Ui.CYAN)' in MAIN)
      and 'compactEmpty("正在读取本地音乐…")' not in MAIN)
check('recent content reveals radially from loader circumference',
      'ViewAnimationUtils.createCircularReveal' in MAIN and 'float startRadius = Ui.dp(this, 26)' in MAIN
      and 'revealHydratedHomeRecentContent();' in MAIN)
hydrate = MAIN[MAIN.find('private void hydrateStartupHomeSections'):MAIN.find('private void growHydratedHomeChildren')]
check('recent hydration no longer re-grows the whole section',
      'growHydratedHomeChildren(homeRecentSection);' not in hydrate)
check('mini player enters from below with spring landing',
      'showMiniPlayerForPlayback(playerPageOpen);' in MAIN and 'miniBar.setTranslationY(Ui.dp(this, 86));' in MAIN
      and '.setDuration(470L).setInterpolator(SpringMotion.LAND)' in MAIN)
check('reduced-motion fallbacks remain explicit',
      'if (SpringMotion.isReducedMotion()) {' in MAIN[MAIN.find('private void showMiniPlayerForPlayback'):MAIN.find('private void buildBusy')])

failed = [name for name, ok in checks if not ok]
if failed:
    print('FAIL:')
    for name in failed: print(' -', name)
    raise SystemExit(1)
print(f'PASS: {len(checks)} V92.9.16 startup-hydration motion regression checks')
