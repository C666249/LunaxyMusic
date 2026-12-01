"""Copy to a disposable Android QA identity; never install over the user's music app."""
from pathlib import Path
import shutil
import re

source = Path(__file__).resolve().parents[1]
target = source / 'qa' / 'android-project'
target.mkdir(parents=True, exist_ok=True)
(target / 'tests').mkdir(exist_ok=True)
shutil.copy2(source / 'tests/playback-chain-lock.json', target / 'tests/playback-chain-lock.json')
for name in ['build.gradle.kts', 'settings.gradle.kts', 'gradle.properties']:
    shutil.copy2(source / name, target / name)
shutil.copytree(source / 'app/src/main', target / 'app/src/main', dirs_exist_ok=True)
shutil.copy2(source / 'app/proguard-rules.pro', target / 'app/proguard-rules.pro')
build = (source / 'app/build.gradle.kts').read_text(encoding='utf-8')
build = re.sub(r'applicationId = "[^"]+"', 'applicationId = "com.xingyu.music.animationqa"', build)
build = build.replace('minSdk = 26', 'minSdk = 26\n        testInstrumentationRunner = "com.xingyu.music.qa.AnimationInstrumentation"')
(target / 'app/build.gradle.kts').write_text(build, encoding='utf-8')
test = target / 'app/src/androidTest/java/com/xingyu/music/qa'
test.mkdir(parents=True, exist_ok=True)
shutil.copy2(source / 'tests/android/AnimationInstrumentation.java', test / 'AnimationInstrumentation.java')
print(target)
