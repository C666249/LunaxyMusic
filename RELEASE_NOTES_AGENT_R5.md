# Lunaxy Agent R5 — Observable Actions + Playlist/Queue Tools

## Processing UI

- Restore one lightweight **处理过程** card per user turn. It is visible immediately so long Agnes/tool waits no longer look frozen.
- The card updates from real app events only: request received → actual tool name → success/failure → final response.
- Tap to expand tool arguments and bounded result previews. This is an auditable execution trace, not model private chain-of-thought.
- R4 latency protections remain unchanged: max 2 tool rounds, 24s primary timeout, 20s finalizer timeout, bounded history/tool payloads, and successful-tool fallback.
- Trace visualization itself makes **zero additional model requests**.

## New saved-playlist tools

- `list_playlists` / `get_playlist`
- `create_playlist` / `rename_playlist` / `delete_playlist`
- `add_songs_to_playlist` / `remove_songs_from_playlist` / `reorder_playlist`

Search/recommendation/playlist results now expose session-scoped `song_ref` values. Write tools consume those refs, so the Agent does not need to search the same song again just to add it to a playlist.

## New playback-queue tools

- `get_play_queue`
- `add_to_queue(position=next|end)`
- `edit_play_queue(action=remove|move|play_at)`
- `play_playlist` — replace the current queue with a saved playlist and start from a selected index.

Queue mutations reuse the existing `PlaybackService` queue APIs (`playQueue`, `enqueueNext`, `enqueueEnd`, `removeAt`, `moveQueueItem`, `playAt`). Locked playback-routing code is not rewritten.

## Safety

All write/visible-action tools still have an App-side intent gate in addition to the model prompt. Creating/deleting/renaming playlists, changing playlist contents, changing the play queue, and starting a playlist are rejected unless the current user message explicitly asks for the corresponding action.

## Validation

- 29 Python regression files: PASS
- Agent Architecture: 45 checks PASS
- Agent Voice/Trace/Markdown: 17 checks PASS
- Agent Playlist/Queue: 31 checks PASS
- Playback Chain Lock: PASS
- Java parser syntax check for modified Agent/MainActivity files: 0 syntax errors
- Full Gradle build still cannot be completed in this container because `services.gradle.org` cannot be resolved for the Gradle 9.5.0 first download.
