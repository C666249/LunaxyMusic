from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
GRADLE = (ROOT / 'app/build.gradle.kts').read_text(encoding='utf-8')
MANIFEST = (ROOT / 'app/src/main/AndroidManifest.xml').read_text(encoding='utf-8')
STRINGS = (ROOT / 'app/src/main/res/values/strings.xml').read_text(encoding='utf-8')
THEME31 = (ROOT / 'app/src/main/res/values-v31/themes.xml').read_text(encoding='utf-8')

if 'applicationId = "com.xingyu.music.beta1"' in GRADLE:
    assert ('versionName = "119-beta"' in GRADLE and 'versionCode = 1191' in GRADLE) or ('versionName = "117-beta"' in GRADLE and 'versionCode = 1171' in GRADLE) or ('versionName = "116-beta"' in GRADLE and 'versionCode = 1161' in GRADLE) or ('versionName = "106-beta"' in GRADLE and 'versionCode = 1061' in GRADLE or ('versionName = "107-beta"' in GRADLE and 'versionCode = 1071' in GRADLE or 'versionName = "110-beta"' in GRADLE and 'versionCode = 1101' in GRADLE) or 'versionName = "110-beta"' in GRADLE and 'versionCode = 1101' in GRADLE)
    assert '<string name="app_name">Lunaxy Music Beta</string>' in STRINGS
    assert MANIFEST.count('@drawable/icon_stardust_beta') >= 3
    assert '@drawable/icon_stardust_beta' in THEME31
    assert 'android:name="com.xingyu.music.beta1.LauncherStarNote"' in MANIFEST
    assert 'android:name="com.xingyu.music.beta1.LauncherXM"' in MANIFEST
    print('PASS: V92.9.22 Beta69 identity isolation')
else:
    assert 'applicationId = "com.xingyu.music"' in GRADLE
    assert ('versionName = "119-stable"' in GRADLE and 'versionCode = 1192' in GRADLE) or ('versionName = "117-stable"' in GRADLE and 'versionCode = 1172' in GRADLE) or ('versionName = "116-stable"' in GRADLE and 'versionCode = 1162' in GRADLE) or ('versionName = "106-stable"' in GRADLE and 'versionCode = 1062' in GRADLE or ('versionName = "107-stable"' in GRADLE and 'versionCode = 1072' in GRADLE or 'versionName = "110-stable"' in GRADLE and 'versionCode = 1102' in GRADLE) or 'versionName = "110-stable"' in GRADLE and 'versionCode = 1102' in GRADLE)
    assert '<string name="app_name">Lunaxy Music</string>' in STRINGS
    assert '@drawable/icon_stardust_beta' not in MANIFEST
    assert '@drawable/icon_stardust_beta' not in THEME31
    print('PASS: V92.9.22 Stable identity')
