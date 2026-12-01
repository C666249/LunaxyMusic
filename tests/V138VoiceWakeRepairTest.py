"""V138: strict isolation and wake-path regression against the uploaded V137 archives."""
from pathlib import Path
import json,hashlib
p=Path(__file__).resolve().parents[1]
channel='Beta' if 'Beta' in p.name else 'Stable'
expected=1381 if channel=='Beta' else 1382
src=p/'app/src/main/java/com/xingyu/music'
qa=p/'qa/android-project/app/src/main/java/com/xingyu/music'
changed={'MainActivity.java','agent/PersonalWakeListener.java','agent/AgentVoiceWakeService.java'}
lock=json.loads((p/'tests/v138-original-unchanged-java.json').read_text())
for filename,oldhash in lock.items():
    # filenames are stored as <prefix>/com-relative-Java-path
    if filename.startswith('qa/android-project/app/'):
        full=qa/filename[len('qa/android-project/app/'):]
    else:
        full=src/filename[len('app/'):]
    assert full.exists(),filename
    assert hashlib.sha256(full.read_bytes()).hexdigest()==oldhash, f'Untouched V137 code changed: {filename}'
assert len(lock)>=300
for name in changed:
    assert (src/name).read_bytes()==(qa/name).read_bytes(),f'QA mirror mismatch: {name}'
main=(src/'MainActivity.java').read_text()
wake=(src/'agent/PersonalWakeListener.java').read_text()
svc=(src/'agent/AgentVoiceWakeService.java').read_text()
speech=(src/'agent/AgentSpeechRecognizer.java').read_text()
assert 'prepareAgentVoiceMicrophone' in main and 'true /* V136-proven default' in main
assert 'cancelAgentSpeechSession(false)' not in main # Direct cancellation avoids accidental asynchronous resume.
training=main.split('private void enrollAgentPersonalWake()',1)[1].split('private void showAgentSettings()',1)[0]
assert '\n        stopAgentVoiceInput();' not in training
for token in ['oldSession.awaitStopped(4000L)','captureTemplate(', '录入成功','cancelled','fresh.size() == 3','saveWakeTemplates(fresh)','resumeAgentWakeAfterForegroundVoice']:
    assert token in training,token
for token in ['SpeechSegmenter','preRoll','AudioSource.MIC','AudioSource.VOICE_RECOGNITION','TRAIN_TIMEOUT_MS = 10000','feedback.accept(', 'AudioRecord 错误','recordOneTemplate()']:
    assert token in wake,token
for token in ['main.postDelayed(this::startListening','if (personalThread == Thread.currentThread()) personalThread = null;', 'stopListeningSources();', 'startPersonalWake()']:
    assert token in svc,token
build=(p/'app/build.gradle.kts').read_text()
assert f'versionCode = {expected}' in build and f'versionName = "138-{channel.lower()}"' in build
assert ('applicationId = "com.xingyu.music.beta1"' if channel=='Beta' else 'applicationId = "com.xingyu.music"') in build
assert not (src/'rhythm').exists()
print(f'PASS V138 {channel}: {len(lock)} unmodified Java files locked, mic/enroll/service scope verified')
