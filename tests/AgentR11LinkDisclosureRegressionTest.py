from pathlib import Path
import hashlib
root=Path(__file__).resolve().parents[1]
checks=[]
def ck(ok,label):
    assert ok,label; checks.append(label)
expected={
 'app/src/main/java/com/xingyu/music/agent/AgentRuntime.java':'a3b7ebf1b13cb08d10cecc8585531c442bfd04405fe53c7c1012e3541ab22f9c',
 'app/src/main/java/com/xingyu/music/agent/AgentConfigStore.java':'09cc3a4e5d9f1497d88295f34e5fb9ec316fa0ab708c8de20b1e98362d7d25bb',
}
for rel,want in expected.items():
    got=hashlib.sha256((root/rel).read_bytes()).hexdigest()
    ck(got==want, f'R5 runtime/config frozen; V3 controlled recommendation-tool extension: {Path(rel).name}')
panel=(root/'app/src/main/java/com/xingyu/music/ui/AgentPanel.java').read_text(encoding='utf-8')
trace=(root/'app/src/main/java/com/xingyu/music/ui/AgentTraceCard.java').read_text(encoding='utf-8')
chev=(root/'app/src/main/java/com/xingyu/music/ui/TodoDisclosureChevronView.java').read_text(encoding='utf-8')
ck('boolean hasSongLinks = applySongLinks(bubble)' in panel and 'bubble.setTextIsSelectable(false)' in panel and 'bubble.setMovementMethod(LinkMovementMethod.getInstance())' in panel,'playable answers give LinkMovementMethod priority after selectability setup')
ck('ds.setUnderlineText(true)' in panel and 'ds.setColor(' not in panel[panel.index('private boolean applySongLinks'):panel.index('/** Keeps the floating composer')],'song actions use underline-only styling without forced blue')
ck('callbacks.onPlaySongLink(target)' in panel,'song title tap dispatches direct-play callback')
ck('for (URLSpan urlSpan : existingUrls) span.removeSpan(urlSpan)' in panel,'playable song action overrides accidental web URL action on the same title')
ck('head.setOnClickListener(v -> toggle())' in trace and 'chevron = new TodoDisclosureChevronView' not in trace,'V104 text-only disclosure without redundant chevrons')
ck('details.measure' in (root/'app/src/main/java/com/xingyu/music/ui/AgentToolTimelineRow.java').read_text() and 'statusIcon.finish(success)' in (root/'app/src/main/java/com/xingyu/music/ui/AgentToolTimelineRow.java').read_text(),'tool details preserve measured disclosure and use native status morph')
ck('maxStagger = open ? 180f : 120f' in trace and 'cap = open ? 42f : 32f' in trace,'FMV-DISCLOSURE-CASCADE-001 capped stagger')
ck('int index = open ? visual : (count - 1 - visual)' in trace,'cascade expands forward and collapses in reverse order')
ck('Math.min(535L, 350L + Math.min(count, 7) * 24L)' in trace and 'Math.min(420L, 270L + Math.min(count, 7) * 18L)' in trace,'measured drawer duration follows skill row-count caps')
ck('final int start = wasVisible ? Math.max(0, detailWrap.getHeight()) : 0' in trace and 'disclosureAnimator.cancel()' in trace,'disclosure retargets from current presented height')
print(f'PASS: {len(checks)} Agent R11 link/disclosure checks')

# R14 allows only extensions to the two READ-only analytics tools and one default bridge;
# every previously registered discovery, playback, playlist and web tool stays frozen.
registry = (root / 'app/src/main/java/com/xingyu/music/agent/AgentToolRegistry.java').read_text(encoding='utf-8') if 'root' in globals() else read('app/src/main/java/com/xingyu/music/agent/AgentToolRegistry.java')
registry_tail = registry[registry.index('        add("get_personalized_recommendations",'):]
from agent_registry_lock import assert_legacy_tail_unchanged
assert_legacy_tail_unchanged(registry, ROOT if 'ROOT' in globals() else root)
env = (root / 'app/src/main/java/com/xingyu/music/agent/AgentEnvironment.java').read_text(encoding='utf-8') if 'root' in globals() else read('app/src/main/java/com/xingyu/music/agent/AgentEnvironment.java')
# V106 adds only agentQueueInsertAt. Verify the entire previous bridge tail is otherwise unchanged.
start = env.index('    /** Insert multiple tracks before the zero-based insertIndex; current playback is preserved. */')
stop = env.index('    void agentQueueRemove(', start)
legacy_env = env[:start] + env[stop:]
env_tail = legacy_env[legacy_env.index('    List<Song> agentRecommendations(String mode, int limit) throws Exception;'):]
assert hashlib.sha256(env_tail.encode('utf-8')).hexdigest() == 'cd864f4490edd00b8c93a4d959b3e604d7b40f6209a96fcab618c25368d76abe', 'legacy environment methods modified'
