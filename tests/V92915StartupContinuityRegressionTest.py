from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
MAIN = (ROOT / 'app/src/main/java/com/xingyu/music/MainActivity.java').read_text(encoding='utf-8')
THEME31 = (ROOT / 'app/src/main/res/values-v31/themes.xml').read_text(encoding='utf-8')
GRADLE = (ROOT / 'app/build.gradle.kts').read_text(encoding='utf-8')

checks = []
def check(name, cond):
    checks.append((name, bool(cond)))

oncreate = MAIN[MAIN.find('@Override protected void onCreate'):MAIN.find('private void scheduleRuntimeInitializationAfterFirstFrame')]
finish = MAIN[MAIN.find('private void finishStartupScene'):MAIN.find('private void loadUiPreferences')]

check('launch shell is built before runtime initialization',
      oncreate.find('buildShell();') >= 0 and oncreate.find('scheduleRuntimeInitializationAfterFirstFrame();') > oncreate.find('buildShell();'))
check('stores and playback binding no longer block first Activity frame',
      'new LibraryStore' not in oncreate and 'bindService(' not in oncreate)
check('runtime initialization is deferred by two animation frames',
      'appRoot.postOnAnimation(() -> appRoot.postOnAnimation(this::initializeRuntimeAfterFirstFrame))' in MAIN)
check('first app-owned frame is the real home starfield with logo',
      'stars.setMotionSpeedMultiplier(animateStartupScene ? 4.8f : 1f);' in MAIN
      and 'startupLogo = new ImageView(this);' in MAIN)
check('mandatory android splash exits quickly into app scene',
      'splashView.remove();' in MAIN
      and 'windowSplashScreenAnimationDuration">90<' in THEME31)
check('startup reveals as soon as home is ready without an artificial hold',
      '760L -' not in MAIN and 'startupRevealAnimator.setDuration(720L)' in MAIN)
check('finished page does not use one whole-layer refresh fade',
      'safeLayer.animate().alpha(1f)' not in finish and 'safeLayer.setAlpha(1f);' in finish)
check('home sections are prepared as independent grow targets',
      'prepareStartupHomeEntrance();' in finish and 'addStartupEntranceTarget(sections.getChildAt(j));' in MAIN)
check('home sections grow with bounded stagger',
      'Math.min(i, 8) * 25f' in MAIN and 'target.setScaleX(.92f + .08f * p)' in MAIN)
check('logo fades softly while home grows',
      'startupLogo.setAlpha(1f - logoP)' in finish and 'playlistStage(elapsed, 0f, 420f)' in finish)
check('starfield launch speed settles continuously into home speed',
      'stars.setMotionSpeedMultiplier(4.8f - 3.8f * playlistStage(progress, 0f, 1f))' in finish)
check('post-start agent and onboarding wait for actual startup completion',
      'continueAfterStartupScene();' in finish and 'handleAgentLaunchIntent(getIntent());' in MAIN[MAIN.find('private void continueAfterStartupScene'):MAIN.find('private void prepareStartupHomeEntrance')])
stable = (('versionName = "92.9.15"' in GRADLE and 'versionCode = 995' in GRADLE)
          or ('versionName = "92.9.16"' in GRADLE and 'versionCode = 997' in GRADLE)
          or ('versionName = "92.9.17"' in GRADLE and 'versionCode = 998' in GRADLE)
          or ('versionName = "92.9.18"' in GRADLE and 'versionCode = 1000' in GRADLE)
          or ('versionName = "92.9.19"' in GRADLE and 'versionCode = 1002' in GRADLE)
          or ('versionName = "92.9.20"' in GRADLE and 'versionCode = 1004' in GRADLE)
          or ('versionName = "92.9.21"' in GRADLE and 'versionCode = 1006' in GRADLE)
          or ('versionName = "92.9.22"' in GRADLE and 'versionCode = 1008' in GRADLE))
beta = (('versionName = "92.9.15-beta63"' in GRADLE and 'versionCode = 996' in GRADLE)
        or ('versionName = "92.9.17-beta64"' in GRADLE and 'versionCode = 999' in GRADLE)
        or ('versionName = "92.9.18-beta65"' in GRADLE and 'versionCode = 1001' in GRADLE)
        or ('versionName = "92.9.19-beta66"' in GRADLE and 'versionCode = 1003' in GRADLE)
        or ('versionName = "92.9.20-beta67"' in GRADLE and 'versionCode = 1005' in GRADLE)
        or ('versionName = "92.9.21-beta68"' in GRADLE and 'versionCode = 1007' in GRADLE)
        or (('versionName = "92.9.22-beta69"' in GRADLE and 'versionCode = 1009' in GRADLE) or ('versionName = "95"' in GRADLE and 'versionCode = 1010' in GRADLE) or ('versionName = "95-beta"' in GRADLE and 'versionCode = 1011' in GRADLE) or (('versionName = "96-beta"' in GRADLE and 'versionCode = 1012' in GRADLE) or (('versionName = "97-beta"' in GRADLE and 'versionCode = 1014' in GRADLE) or (('versionName = "98.1-beta"' in GRADLE and 'versionCode = 1015' in GRADLE) or (('versionName = "99-beta"' in GRADLE and 'versionCode = 1017' in GRADLE) or ('versionName = "101-beta"' in GRADLE and 'versionCode = 1019' in GRADLE))))) or (('versionName = "96"' in GRADLE and 'versionCode = 1011' in GRADLE) or ('versionName = "97"' in GRADLE and 'versionCode = 1013' in GRADLE)) or (('versionName = "96-beta"' in GRADLE and 'versionCode = 1012' in GRADLE) or (('versionName = "97-beta"' in GRADLE and 'versionCode = 1014' in GRADLE) or (('versionName = "98.1-beta"' in GRADLE and 'versionCode = 1015' in GRADLE) or (('versionName = "99-beta"' in GRADLE and 'versionCode = 1017' in GRADLE) or ('versionName = "101-beta"' in GRADLE and 'versionCode = 1019' in GRADLE))))) or (('versionName = "96"' in GRADLE and 'versionCode = 1011' in GRADLE) or ('versionName = "97"' in GRADLE and 'versionCode = 1013' in GRADLE))))
check('V92.9.15+ channel identity', (('versionName = "119-stable"' in GRADLE and 'versionCode = 1192' in GRADLE)) or (('versionName = "117-stable"' in GRADLE and 'versionCode = 1172' in GRADLE)) or stable or beta or (('versionName = "103-beta"' in GRADLE and 'versionCode = 1031' in GRADLE) or (('versionName = "104-beta"' in GRADLE and 'versionCode = 1041' in GRADLE) or (('versionName = "105-beta"' in GRADLE and 'versionCode = 1051' in GRADLE or (('versionName = "106-beta"' in GRADLE and 'versionCode = 1061' in GRADLE or ('versionName = "107-beta"' in GRADLE and 'versionCode = 1071' in GRADLE or 'versionName = "110-beta"' in GRADLE and 'versionCode = 1101' in GRADLE))))))) or (('versionName = "103-stable"' in GRADLE and 'versionCode = 1032' in GRADLE) or (('versionName = "104-stable"' in GRADLE and 'versionCode = 1042' in GRADLE) or (('versionName = "105-stable"' in GRADLE and 'versionCode = 1052' in GRADLE or (('versionName = "106-stable"' in GRADLE and 'versionCode = 1062' in GRADLE or ('versionName = "107-stable"' in GRADLE and 'versionCode = 1072' in GRADLE or 'versionName = "110-stable"' in GRADLE and 'versionCode = 1102' in GRADLE))))))))

failed = [name for name, ok in checks if not ok]
if failed:
    print('FAIL:')
    for name in failed: print(' -', name)
    raise SystemExit(1)
print(f'PASS: {len(checks)} V92.9.15 startup-continuity regression checks')
