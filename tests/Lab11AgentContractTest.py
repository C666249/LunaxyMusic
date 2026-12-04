from pathlib import Path

root = Path(__file__).resolve().parents[1]
source = root / "app/src/main/java/com/xingyu/music"


def read(path):
    return (source / path).read_text(encoding="utf-8")


config = read("agent/AgentConfigStore.java")
runtime = read("agent/AgentRuntime.java")
wake = read("agent/AgentVoiceWakeService.java")
activity = read("MainActivity.java")
panel = read("ui/AgentPanel.java")
assert "deepseek_api_key" in config and "snapshot()" in config
assert "https://api.deepseek.com" in config and "deepseek-flash" in config
assert "JSONArray turn = cloneArray(history)" in runtime
assert 'history.put(assistant)' not in runtime
assert "new JSONObject(rawArgs)" in runtime and "工具参数不是有效的 JSON" in runtime
assert "pauseForDictation" in activity and "oldMic.join(" in wake
assert "pendingNotificationCommand" in wake and "EXTRA_QUERY, pendingNotificationCommand" in wake
assert "AgentHeaderFog" in panel and "new StarfieldView(context)" in panel
assert "AgentDockScrimDrawable" in panel
print("PASS: Lab 11 provider, tool transcript, voice handoff and UI integration")
