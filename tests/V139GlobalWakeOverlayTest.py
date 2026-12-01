"""V139: actual all-screen wake orchestration and frozen V138 scope."""
from pathlib import Path
import hashlib,json,re
p=Path(__file__).resolve().parents[1]
channel='Beta' if 'Beta' in p.name else 'Stable'
version=1391 if channel=='Beta' else 1392
prod=p/'app/src/main/java/com/xingyu/music'
qa=p/'qa/android-project/app/src/main/java/com/xingyu/music'
changed=['MainActivity.java','agent/AgentRuntime.java','agent/AgentVoiceWakeService.java','agent/GlobalWakeCard.java']
lock=json.loads((p/'tests/v139-protected-v138-java.json').read_text())
for rel,digest in lock.items():
    prefix='qa/android-project/app' if rel.startswith('qa/android-project/app/') else 'app'
    name=rel[len(prefix)+1:]
    location=(prod if prefix=='app' else qa)/name
    assert location.exists(),rel
    assert hashlib.sha256(location.read_bytes()).hexdigest()==digest, 'V138 untouched file changed: '+rel
for name in changed:
    assert (prod/name).read_bytes()==(qa/name).read_bytes(), 'QA differs: '+name
activity=(prod/'MainActivity.java').read_text()
service=(prod/'agent/AgentVoiceWakeService.java').read_text()
card=(prod/'agent/GlobalWakeCard.java').read_text()
runtime=(prod/'agent/AgentRuntime.java').read_text()
recognizer=(prod/'agent/AgentSpeechRecognizer.java').read_text()
wake=(prod/'agent/PersonalWakeListener.java').read_text()
assert 'TYPE_APPLICATION_OVERLAY' in card and 'Settings.canDrawOverlays' in service
assert 'screenH / 3' in card and 'BoundedScrollView' in card and 'scrollToLatest' in card
assert all(x in card for x in ('AgentOrbView','LatticeLoaderView','AgentToolTimelineRow','finishAfterDelay','hideNow'))
assert all(x in service for x in ('oldMic.join(1900L)', 'startGlobalCommandRecognition','new AgentSpeechRecognizer(this','MainActivity.dispatchGlobalWakeCommand','endGlobalSession(true)','releaseGlobalAndRearm'))
assert 'true /* same local-Vosk-first path as V137 Agent dictation */' in service
assert 'activeVoiceHost' in activity and 'dispatchGlobalWakeCommand' in activity and 'globalWakeFuture.cancel(true)' in activity
assert 'ACTION_MANAGE_OVERLAY_PERMISSION' in activity and '授权全局唤醒横幅' in activity
assert 'sendCancellable' in runtime and 'Thread.currentThread().isInterrupted()' in runtime
assert 'AudioSource.MIC' in wake and 'SpeechSegmenter' in wake
assert 'true /* V136-proven default' in activity and 'OfflineAgentSpeech' in recognizer
assert 'versionCode = '+str(version) in (p/'app/build.gradle.kts').read_text()
assert ('applicationId = "com.xingyu.music.beta1"' if channel=='Beta' else 'applicationId = "com.xingyu.music"') in (p/'app/build.gradle.kts').read_text()
print(f'PASS V139 {channel}: {len(lock)} unmodified V138 sources protected, wake/overlay/Agent timeline/cancel/versions verified')
