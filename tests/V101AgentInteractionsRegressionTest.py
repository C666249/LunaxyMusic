"""V101 source-level integration contracts for the native interactions."""
from pathlib import Path
r=Path(__file__).resolve().parents[1]
s=r/'app/src/main/java/com/xingyu/music'
qa=r/'qa/android-project/app/src/main/java/com/xingyu/music'
panel=(s/'ui/AgentPanel.java').read_text()
drawer=(s/'ui/AgentSessionDrawer.java').read_text()
activity=(s/'MainActivity.java').read_text()
assert 'showMessageActions(v, text.trim());' in panel
assert '"⧉   复制消息"' in panel and '"✎   修改并重发"' in panel
assert 'setInputText(text.trim());' in panel and 'focusInput();' in panel
assert 'markPermissionPromptReady()' in panel
assert 'allow.setEnabled(false);' in panel and 'permissionAcceptButton.setEnabled(true);' in panel
assert 'cancel.setOnClickListener' in panel and 'clearPermissionPrompt();' in panel
assert 'public void appendAssistant(String text) {' in panel and 'completeExecution(true,' in panel
assert 'public void showError(String message) {' in panel and 'orb.setPhase(AgentOrbView.Phase.ERROR);' in panel
assert 'isAgentConsentDenial(toolName, preview)' in activity
assert 'pendingConsentTool[0] = toolName;' in activity
assert 'agentPanel.markPermissionPromptReady();' in activity
assert 'agentPendingTurns > 0 || !conversationId.equals(activeAgentConversationId)' in activity
assert 'showConversationMenu(c, v);' in drawer
assert 'revealConversationRows()' in drawer and 'animateSurface(card);' in drawer
assert 'Color.rgb(60, 34, 91)' in drawer
for f in ('ui/AgentPanel.java','ui/AgentSessionDrawer.java','ui/AgentDrawerAuroraView.java'):
 assert (s/f).read_bytes()==(qa/f).read_bytes(),f+' QA mirror drift'
print('PASS V101 permission card lifecycle, user message long-press menu, contextual drawer choreography and QA mirrors')
