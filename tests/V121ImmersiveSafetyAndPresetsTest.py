"""V121 no-Android-runtime contracts: persisted budgets, request cancellation, Agent fidelity and locks."""
from pathlib import Path
import hashlib,json,re
for channel in (('Beta',) if 'Beta' in Path(__file__).resolve().parents[1].name else ('Stable',)):
 root=Path(__file__).resolve().parents[1]
 src=root/'app/src/main/java/com/xingyu/music'
 service=(src/'playback/PlaybackService.java').read_text()
 main=(src/'MainActivity.java').read_text()
 hub=(src/'data/AudioProviderHub.java').read_text()
 registry=(src/'agent/AgentToolRegistry.java').read_text()
 attempt=(src/'data/ResolutionAttempt.java').read_text()
 gradle=(root/'app/build.gradle.kts').read_text()
 assert re.search(r'DEFAULT_IMMERSIVE_TIMEOUT_SECONDS\s*=\s*10;',service)
 assert 'seconds == 5 || seconds == 10 || seconds == 15 || seconds == 20' in service
 assert 'getInt(\n                        IMMERSIVE_TIMEOUT_PREF_KEY, DEFAULT_IMMERSIVE_TIMEOUT_SECONDS)' in service
 assert 'immersiveTimeoutSeconds = storedImmersiveTimeoutSeconds(this);' in service
 assert 'putInt(IMMERSIVE_TIMEOUT_PREF_KEY, seconds).apply()' in service
 assert 'scheduleImmersiveDeadline(false);' in service
 assert 'priorAnchor > 0L ? priorAnchor : now' in service and 'SystemClock.elapsedRealtime()' in service
 assert 'immersiveTimeoutSeconds * 1000L' in service and 'main.postDelayed(immersiveDeadline, remainingMs)' in service
 assert 'clearImmersiveDeadline();\n        cancelImmersiveResolution();' in service
 assert 'user-policy SKIPPED (neutral)' in service and 'cancelImmersiveResolution();' in service
 assert 'recordIfActive(Runnable write)' in attempt and 'public synchronized void cancel()' in attempt
 assert 'recordIfActive(attempt, () -> {' in hub and 'requireActive(attempt);' in hub
 assert 'new String[presets.length]' in main and 'int[] presets = {5, 10, 15, 20}' in main
 assert '沉浸等待时间  ·  ' in main and 'showImmersiveTimeoutPicker();' in main
 assert 'selectedImmersiveTimeoutSeconds()' in main and 'showModeToast("沉浸等待调整为 " + seconds' in main
 assert '"已开启沉浸模式 · " + selectedImmersiveTimeoutSeconds()' in main
 assert 'PlaybackService.storedImmersiveTimeoutSeconds(context) * 1000' in registry
 assert '用户设定的5/10/15/20秒（默认10秒）' in registry
 assert 'normal-unlimited' in service and 'if (!immersiveListening || !playbackRequested' in service
 expectedCode=1211 if channel=='Beta' else 1212
 assert f'versionCode = {expectedCode}' in gradle and f'versionName = "121-{channel.lower()}"' in gradle
 assert f'LunaxyMusic-V121-{channel}-debug.apk' in gradle
 lock=json.loads((root/'tests/playback-chain-lock.json').read_text())
 for key in ('app/src/main/java/com/xingyu/music/playback/PlaybackService.java','app/src/main/java/com/xingyu/music/data/AudioProviderHub.java','app/src/main/java/com/xingyu/music/data/SourceCoordinator.java'):
  assert lock[key]==hashlib.sha256((root/key).read_bytes()).hexdigest(),(channel,key)
 assert all(f.read_bytes()==(root/'qa/android-project/app/src/main/java'/f.relative_to(root/'app/src/main/java')).read_bytes() for f in (root/'app/src/main/java').rglob('*.java'))
 print('PASS',channel,'28 V121 checks: timeout presets / neutral skip / cancellation / version / lock / QA mirror')
