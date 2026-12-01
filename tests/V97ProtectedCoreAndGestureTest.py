from pathlib import Path
import hashlib
r=Path(__file__).resolve().parents[1]
s=r/'app/src/main/java/com/xingyu/music'
qa=r/'qa/android-project/app/src/main/java/com/xingyu/music'
rt=(s/'agent/AgentRuntime.java').read_text()
marker='    public void send(String input, Listener listener)'
assert marker in rt
assert hashlib.sha256(rt[rt.index(marker):].encode()).hexdigest()=="b6e33f8c20847a7bf18dec4f6b3b76b4bc10a2479ea28385844d512bf4aabf94", 'V109 runtime tail changed unexpectedly; see V109RuntimePreservationTest for strict V108 normalized baseline'
assert 'restoreConversation(final JSONArray visibleTurns)' in rt
assert 'int budget = 7800' in rt
assert '"user".equals(role) || "assistant".equals(role)' in rt
ui=(s/'ui/AgentPanel.java').read_text()
assert 'onInterceptTouchEvent(MotionEvent e)' in ui
assert 'onTouchEvent(MotionEvent e)' in ui
assert 'conversationDrawer.setProgress(startingDrawerProgress+' in ui
assert 'conversationDrawer.haltAnimation()' in ui
assert 'scroll.smoothScrollTo(0, latestScrollY());' in ui
assert ui.count('scroll.scrollTo(')==2
assert 'AgentSessionDrawer' in ui
nd=(s/'ui/AgentSessionDrawer.java').read_text()
for symbol in ('void setProgress(float p)','void animateTo(float target)','void haltAnimation()', 'private void renderList()', 'getVisibility()'):
    assert symbol in nd
assert 'new AgentDrawerAuroraView(c)' in nd and 'private GradientDrawable fogSurface' in nd
main=(s/'MainActivity.java').read_text()
assert 'new FavoriteTrackRadioV97(' in main
assert 'RecommendationRefreshV97.invalidateDailySnapshot' in main
assert 'recommendations.privateLocalPreview' not in main[main.index('    private void openPrivateRadio()'):main.index('    private String recommendationSubtitle(',main.index('    private void openPrivateRadio()'))]
assert 'agentPendingTurns > 0' in main
assert 'restoreAgentConversation(' in main
for cls in ('data/AgentConversationStore.java','data/FavoriteTrackRadioV97.java','data/TrackNeighborDiscovery.java','data/RecommendationRefreshV97.java','data/LightweightAudioFeatures.java','ui/AgentSessionDrawer.java'):
    assert (s/cls).read_bytes()==(qa/cls).read_bytes(),cls+' QA drift'
print('PASS V97 loop hash, real reverse gesture, bounded context, favorite radio, daily refresh, dual source mirrors')
