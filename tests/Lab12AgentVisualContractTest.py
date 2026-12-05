from pathlib import Path

source = Path(__file__).resolve().parents[1] / "app/src/main/java/com/xingyu/music"
activity = (source / "MainActivity.java").read_text(encoding="utf-8")
panel = (source / "ui/AgentPanel.java").read_text(encoding="utf-8")
settings = activity.split("private void showAgentSettings()", 1)[1].split("private EditText agentSettingInput", 1)[0]
assert "agentPanel.setWindowInsets(systemTopInset, systemBottomInset)" in activity
assert "headerFog.glassHeightPx(), Gravity.TOP" in panel and "headerParams.topMargin = top +" in panel
assert "Gravity.BOTTOM" in panel and "bottomFog = new AgentHeaderFog" in panel
assert "scroll.setClipToPadding(false)" in panel and "int dockClearAt = bottomDock.getHeight()" in panel
assert "updateFogBounds(paddingTop, dockClearAt)" in panel
fog = (source / "ui/AgentHeaderFog.java").read_text(encoding="utf-8")
assert "params.height = clearAt" in fog and "0x000000" in fog
assert "float coverage = 1f - t * t * (3f - 2f * t)" in fog
assert "recordBlur(softFog" in fog and "recordBlur(fog" in fog
assert "coverage * coverage" in fog and "transcript.drawCaptured(capture)" in fog
assert "composer.setBackground" not in panel
assert 'modalButton("启用此模型并测试", false)' in settings
assert "positionElasticTabIndicator(providerTabs, providerInk, selected, 2, true)" in settings
assert 'modalButton("DeepSeek"' not in settings and 'modalButton("Agnes / 兼容接口"' not in settings
print("PASS: edge-to-edge Agent fog, borderless composer and shared elastic model tabs")
