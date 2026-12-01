from pathlib import Path
import hashlib

ROOT = Path(__file__).resolve().parents[1]

def read(rel):
    return (ROOT / rel).read_text(encoding='utf-8')

def sha(rel):
    return hashlib.sha256((ROOT / rel).read_bytes()).hexdigest()

# R5 runtime and config frozen; registry/bridge allow scoped Music Intelligence 3.0 extension: R10 must not alter model loop, tools schema, bridge interface or config.
EXPECTED = {
    'app/src/main/java/com/xingyu/music/agent/AgentRuntime.java': 'a3b7ebf1b13cb08d10cecc8585531c442bfd04405fe53c7c1012e3541ab22f9c',
    'app/src/main/java/com/xingyu/music/agent/AgentConfigStore.java': '09cc3a4e5d9f1497d88295f34e5fb9ec316fa0ab708c8de20b1e98362d7d25bb',
}
for rel, expected in EXPECTED.items():
    assert sha(rel) == expected, f'frozen Agent core changed: {rel}'

main = read('app/src/main/java/com/xingyu/music/MainActivity.java')
panel = read('app/src/main/java/com/xingyu/music/ui/AgentPanel.java')
fog = read('app/src/main/java/com/xingyu/music/ui/AgentFogBackdrop.java')

# Search core: concurrent small pass -> SearchRanker -> confidence gate -> widened pass.
assert 'agentSearchFourSources(providerQuery, firstPerSource, 7200L)' in main
assert 'SearchRanker.mergeAndRank(cleanAgentCatalogQuery(rawQuery)' in main
assert 'if (!hasHighConfidenceAgentMatch(query, ranked))' in main
assert 'String wideQuery = widenAgentCatalogQuery(providerQuery);' in main
assert 'agentSearchFourSources(wideQuery, 20, 7200L)' in main
assert 'SearchRanker.recordingQualityBias(song)' in main
assert 'if (out.size() >= safeLimit) break;' in main

# UI-only clickable song bridge; direct playback never adds another Agnes turn.
assert 'rememberAgentLinkSongs(out);' in main
assert 'onPlaySongLink(Song song)' in main
assert 'agentPlaySong(song);' in main
assert 'setSongCandidates(List<Song> songs)' in panel
assert 'applySongLinks(bubble);' in panel
assert 'new ClickableSpan()' in panel

# Header/dock float above transcript instead of consuming transcript layout height.
assert 'addView(scroll, Ui.frame(-1, -1, Gravity.FILL));' in panel
assert 'Ui.frame(-1, Ui.dp(context, 62), Gravity.TOP)' in panel
assert 'Ui.frame(-1, -2, Gravity.BOTTOM)' in panel
assert 'AgentDockScrimDrawable' in panel

# Fog backdrop replaces pure black Agent background.
assert 'setBackground(new AgentFogBackdrop' in panel
assert 'RadialGradient' in fog and 'LinearGradient' in fog
assert 'setBackgroundColor(AppearanceSystem.isLight() ? Color.rgb(246, 247, 250) : Color.rgb(6, 7, 11))' not in panel

print('Agent R10 search/UI regression: PASS')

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
