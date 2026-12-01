from pathlib import Path
import hashlib
p=Path(__file__).resolve().parents[1]
channel='Beta' if 'Beta' in p.name else 'Stable'
main=(p/'app/src/main/java/com/xingyu/music/MainActivity.java').read_text()
rec=(p/'app/src/main/java/com/xingyu/music/agent/AgentSpeechRecognizer.java').read_text()
off=(p/'app/src/main/java/com/xingyu/music/agent/OfflineAgentSpeech.java').read_text()
assert 'prepareAgentVoiceMicrophone' in main
assert 'private void pauseAgentWakeForForegroundVoice()' in main
assert 'private void resumeAgentWakeAfterForegroundVoice()' in main
assert 'new AgentSpeechRecognizer(this, new AgentSpeechRecognizer.Callback()' in main
assert 'true /* V136-proven default' in main
assert 'sendAgentMessage(clean);' in main
assert 'OfflineAgentSpeech' in rec and 'awaitStopped' in rec and 'startOffline' in rec
assert 'vosk-model-small-cn-0.22' in off
assert 'AudioRecord' in off and 'new Recognizer(model, 16000f)' in off
assert 'com.xingyu.music.rhythm' not in main
assert not (p/'app/src/main/java/com/xingyu/music/rhythm').exists()
assert not (p/'app/src/main/java/com/xingyu/music/agent/VoiceDiagnosticActivity.java').exists()
assert not (p/'app/src/main/java/com/xingyu/music/agent/WakePhraseMatcher.java').exists()
for name in ['MainActivity.java','agent/AgentSpeechRecognizer.java','agent/OfflineAgentSpeech.java']:
    a=p/'app/src/main/java/com/xingyu/music'/name
    b=p/'qa/android-project/app/src/main/java/com/xingyu/music'/name
    assert a.read_bytes()==b.read_bytes(),name
assets=p/'app/src/main/assets/agent-speech/vosk-model-small-cn-0.22.zip'
assert assets.stat().st_size>8_000_000
b=(p/'app/build.gradle.kts').read_text()
assert f'versionCode = {1391 if channel=="Beta" else 1392}' in b
assert f'versionName = "139-{channel.lower()}"' in b
assert f'applicationId = "com.xingyu.music{ ".beta1" if channel=="Beta" else ""}"' in b
print('PASS V137 voice-only scope '+channel)
