from pathlib import Path
import hashlib

root = Path(__file__).resolve().parents[1]
ui = (root / 'app/src/main/java/com/xingyu/music/ui/AgentPanel.java').read_text(encoding='utf-8')
mirror = (root / 'qa/android-project/app/src/main/java/com/xingyu/music/ui/AgentPanel.java').read_text(encoding='utf-8')
assert ui == mirror, 'QA mirror must match production AgentPanel'
assert 'new ScrollView(context)' in ui, 'native transcript ScrollView must be preserved'
assert 'scroll.smoothScrollTo(0, latestScrollY());' in ui, 'explicit button should glide to newest'
assert 'observeTranscriptGesture(event)' in ui, 'reader gestures must disable live follow'
assert 'if (followLatest) scheduleFollowLatest();' in ui, 'live-follow must be conditional'
assert 'messages.addOnLayoutChangeListener' in ui, 'live tool disclosures must update as they grow'
assert 'scroll.postOnAnimation(' in ui, 'live follow must be coalesced once per frame'
assert 'latestJump.setRunning(true);' in ui and 'latestJump.setRunning(false);' in ui, 'processing state morph must be wired'
assert 'scroll.post(() -> { scroll.scrollTo(0, 0); updateLatestJumpVisibility(); })' in ui, 'navigation may preserve old-position reset'
for token in ('public void beginExecution()', 'public void beginTool(', 'public void finishTool(', 'public void appendAssistant(', 'private void syncKeyboardInset()', 'scroll.setPadding(', 'private void addBubble('):
    assert token in ui, f'existing chat and keyboard path must remain: {token}'
expected={
    'AgentRuntime.java': 'a3b7ebf1b13cb08d10cecc8585531c442bfd04405fe53c7c1012e3541ab22f9c',
    'AgentConfigStore.java': '09cc3a4e5d9f1497d88295f34e5fb9ec316fa0ab708c8de20b1e98362d7d25bb',
}
for filename, sha in expected.items():
    actual=hashlib.sha256((root / 'app/src/main/java/com/xingyu/music/agent' / filename).read_bytes()).hexdigest()
    assert actual == sha, f'Agent toolchain drifted: {filename}'
# R14 only extends the *first two read-only tool definitions*. Verify every legacy
# recommendation/playback/playlist/queue/web tool implementation is byte-identical to R13.
registry = (root / 'app/src/main/java/com/xingyu/music/agent/AgentToolRegistry.java').read_text(encoding='utf-8')
registry_tail = registry[registry.index('        add("get_personalized_recommendations",'):]
from agent_registry_lock import assert_legacy_tail_unchanged
assert_legacy_tail_unchanged(registry, root)
env = (root / 'app/src/main/java/com/xingyu/music/agent/AgentEnvironment.java').read_text(encoding='utf-8')
# Restore only V106's new queue-insertion bridge declaration before hashing the V105 legacy contract.
start = env.index('    /** Insert multiple tracks before the zero-based insertIndex; current playback is preserved. */')
stop = env.index('    void agentQueueRemove(', start)
legacy_env = env[:start] + env[stop:]
env_tail = legacy_env[legacy_env.index('    List<Song> agentRecommendations(String mode, int limit) throws Exception;'):]
assert hashlib.sha256(env_tail.encode('utf-8')).hexdigest() == 'cd864f4490edd00b8c93a4d959b3e604d7b40f6209a96fcab618c25368d76abe', 'old bridge methods modified'
print('PASS: conditional live follow, user-scroll pause, explicit latest jump, frozen agent core')
