from pathlib import Path
root=Path(__file__).resolve().parents[1]
registry=(root/'app/src/main/java/com/xingyu/music/agent/AgentToolRegistry.java').read_text(encoding='utf-8')
env=(root/'app/src/main/java/com/xingyu/music/agent/AgentEnvironment.java').read_text(encoding='utf-8')
main=(root/'app/src/main/java/com/xingyu/music/MainActivity.java').read_text(encoding='utf-8')
runtime=(root/'app/src/main/java/com/xingyu/music/agent/AgentRuntime.java').read_text(encoding='utf-8')
panel=(root/'app/src/main/java/com/xingyu/music/ui/AgentPanel.java').read_text(encoding='utf-8')
checks=[]
def ck(ok,label): assert ok,label; checks.append(label)
for name in ['list_playlists','get_playlist','create_playlist','rename_playlist','delete_playlist','add_songs_to_playlist','remove_songs_from_playlist','reorder_playlist','get_play_queue','add_to_queue','edit_play_queue','play_playlist']:
    ck(('add("'+name+'"') in registry, 'registered '+name)
ck('song_ref' in registry and 'MAX_SONG_REFS = 256' in registry and 'resolveSongRefs' in registry,'song refs bridge search/recommendation results to write tools without re-searching')
ck('array:string' in registry and 'property.put("type", "array")' in registry,'OpenAI schemas support string arrays for song refs')
for method in ['agentCreatePlaylist','agentRenamePlaylist','agentDeletePlaylist','agentAddSongsToPlaylist','agentRemoveSongsFromPlaylist','agentSetPlaylistOrder','agentQueueSnapshot','agentPlayQueue','agentQueueAdd','agentQueueRemove','agentQueueMove','agentQueuePlayAt']:
    ck(method in env and method in main, 'environment bridge '+method)
ck('store.createPlaylist' in main and 'store' not in registry,'tool layer mutates playlists only through AgentEnvironment')
ck('playQueue(copy, safe)' in main and 'playback.enqueueNext' in main and 'playback.enqueueEnd' in main,'queue tools reuse existing PlaybackService queue API')
ck('sideEffectAllowed(name, input)' in runtime and 'if (!"open_external_browser".equals(toolName)) return true;' in runtime,'local music writes bypass keyword gate; external browser still explicit')
ck('new AgentTraceCard' in panel and '参数 ' in panel and '结果 ' in panel,'visible trace can expand to real tool parameters and result summaries')
ck('MAX_TOOL_ROUNDS = 2' in runtime,'new playlist/queue tools do not increase provider round-trip budget')
print(f'PASS: {len(checks)} Agent playlist/queue capability checks')
