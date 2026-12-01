from pathlib import Path
import hashlib, zipfile, json
p = Path(__file__).resolve().parents[1]
channel = "Beta" if "Beta" in p.name else "Stable"
code = 1401 if channel == "Beta" else 1402
prod = p / "app/src/main/java/com/xingyu/music"
qa = p / "qa/android-project/app/src/main/java/com/xingyu/music"
changed = ("MainActivity.java", "agent/PersonalWakeListener.java", "agent/AgentVoiceWakeService.java")
for name in changed:
    assert (prod / name).read_bytes() == (qa / name).read_bytes(), name
wake = (prod / changed[1]).read_text()
service = (prod / changed[2]).read_text()
activity = (prod / changed[0]).read_text()
assert "MAX_MATCH_THRESHOLD = .75f" in wake and "MIN_MATCH_THRESHOLD = .63f" in wake
assert "BASE_RMS_GATE = .0042f" in wake and "class SpeechSegmenter" in wake
assert "音频采样正常" in wake and "匹配 %.2f / 阈值 %.2f" in wake
assert "wakeEpoch" in service and "listenerEpoch == wakeEpoch" in service
assert "queuedEpoch != wakeEpoch" in service
assert "oldMic.join(1900L)" in service and "awaitStopped(4000L)" in service
assert "ACTION_PREVIEW_CARD" in service and "测试全局横幅显示" in activity
assert "0.7" not in service # no effect on music progress/UI
assert ("versionCode = " + str(code)) in (p / "app/build.gradle.kts").read_text()
appId = "com.xingyu.music.beta1" if channel == "Beta" else "com.xingyu.music"
assert ('applicationId = "' + appId + '"') in (p / "app/build.gradle.kts").read_text()
lock = json.loads((p / "tests/V140ProtectedV139Sources.json").read_text())
for name, expected in lock.items():
    assert hashlib.sha256((p/name).read_bytes()).hexdigest() == expected, "Protected V139 Java changed: " + name
assert len(lock) >= 310
print(f"PASS {len(lock)} protected V139 Java sources unchanged")
print(f"PASS V140 {channel}: scoped wake callbacks, diagnostics, overlays, identity and V138 detector frozen")
