from pathlib import Path
import hashlib
root=Path(__file__).resolve().parents[1]
expected={
 'app/src/main/java/com/xingyu/music/agent/AgentRuntime.java':'a3b7ebf1b13cb08d10cecc8585531c442bfd04405fe53c7c1012e3541ab22f9c',
 'app/src/main/java/com/xingyu/music/agent/AgentConfigStore.java':'09cc3a4e5d9f1497d88295f34e5fb9ec316fa0ab708c8de20b1e98362d7d25bb',
}
checks=[]
def ck(ok,label):
    assert ok,label; checks.append(label)
for rel,want in expected.items():
    got=hashlib.sha256((root/rel).read_bytes()).hexdigest()
    ck(got==want, f'R5 runtime/config frozen; V3 controlled recommendation-tool extension: {Path(rel).name}')
main=(root/'app/src/main/java/com/xingyu/music/MainActivity.java').read_text(encoding='utf-8')
panel=(root/'app/src/main/java/com/xingyu/music/ui/AgentPanel.java').read_text(encoding='utf-8')
trace=(root/'app/src/main/java/com/xingyu/music/ui/AgentTraceCard.java').read_text(encoding='utf-8')
lattice=(root/'app/src/main/java/com/xingyu/music/ui/LatticeLoaderView.java').read_text(encoding='utf-8')
ck('for (int slot = 0; slot < 5; slot++)' in main and 'slot == 2' in main and 'agentNavItem' in main,'Agent remains center visual slot without becoming a fifth root-tab state')
ck('activeTrace = new AgentTraceCard' in panel and 'messages.addView(activeTrace' in panel and 'root.addView(status' not in panel,'thinking row is inline under each prompt, not a global top banner')
ck('new LatticeLoaderView(context)' in trace and 'lattice.setDone(label)' in trace,'supplied lattice animation lives inside each execution row')
ck('private static final int[] ORBIT = {0, 1, 2, 7, -1, 3, 6, 5, 4};' in lattice and 'CYCLE_MS = 864L' in lattice,'3x3 orbit timing preserved')
ck('SETTLE_STAGGER_MS' in lattice and 'state == State.DONE ? Ui.GREEN' in lattice and 'contains(DONE' not in lattice,'completion settles all nine cells to green instead of a check glyph')
ck('ValueAnimator.ofInt(start, target)' in trace and 'head.setOnClickListener(v -> toggle())' in trace and 'animateRows(open)' in trace,'Text-tap disclosure preserves measured height and cascade')
ck('getWindowVisibleDisplayFrame' in panel and 'bottomDock.animate().translationY(targetY)' in panel and 'scroll.setPadding' in panel,'composer follows IME and preserves readable chat content')
ck('input.setMaxHeight' in panel and 'new LinearLayout.LayoutParams(0, -2, 1f)' in panel,'composer grows with multiline input instead of clipping it')
ck('bubble.setBackgroundColor(Color.TRANSPARENT)' in panel and 'MarkdownRenderer.apply' in panel,'assistant answer uses cardless commercial chat presentation with Markdown rendering')
print(f'PASS: {len(checks)} R9 conversational UI checks')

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
