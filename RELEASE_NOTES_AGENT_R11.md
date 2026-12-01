# Lunaxy Agent R11 (Beta69)

R11 is a presentation-only refinement on top of R10. The R5 Agent calling core remains frozen.

## Fixed: direct-play song titles

- Fixed the R10 Android span interaction bug where `setTextIsSelectable(true)` was applied after `LinkMovementMethod`, replacing the movement method on some devices and leaving underlined song titles inert.
- Playable song titles now give tap handling priority and dispatch directly to the existing `onPlaySongLink -> agentPlaySong -> playPickedSong` path.
- Song actions no longer force blue/bold URL styling. They preserve surrounding typography and add only a light underline.
- No extra Agnes request is made when a song title is tapped.

## FMV 2.8.0 disclosure motion

- `FMV-DISCLOSURE-TODO-001`: replaced the text glyph with a single native chevron geometry. The same object rotates `0° <-> 180°` over 420ms with `cubic-bezier(.22,1.35,.36,1)` and live retargeting.
- Press feedback uses the Todo-style 0.90 scale touch response.
- `FMV-DISCLOSURE-CASCADE-001`: tool-detail rows now use a measured drawer plus capped stagger.
  - Expand: first-to-last; 58ms base delay; <=42ms step; <=180ms total stagger; 245ms row reveal.
  - Collapse: last-to-first; <=32ms step; <=120ms total stagger; 175ms row collapse.
  - Drawer duration adapts to row count with the skill caps (535ms open / 420ms close).
  - Rapid reversal starts from the current displayed height and row state instead of snapping to an endpoint.
- Reduced Motion falls back to immediate semantic state changes.

## Core protection

The following R5 core files are unchanged byte-for-byte:

- `AgentRuntime.java` — `936702017a015491d69c240fff0dc2f2abf5301cebe76a5bf4253000a5ba1d16`
- `AgentToolRegistry.java` — `d2bc21bdc281fb15fbb815b12da217b9df95b86b52bca5e17642183c35cdba88`
- `AgentEnvironment.java` — `7d5c27386a6aeb67d06c96d53ed428f78f8a8b816de1bd5d2dc7009f6f48ec3b`
- `AgentConfigStore.java` — `09cc3a4e5d9f1497d88295f34e5fb9ec316fa0ab708c8de20b1e98362d7d25bb`

R10's adaptive catalog-search bridge is also retained; R11 does not alter the Agent calling loop or tool schemas.

## Validation

- Beta Python regression scripts: all passed.
- `AgentR11LinkDisclosureRegressionTest.py`: 13/13 passed.
- R5 core hash lock: passed.
- Playlist/queue capability regression: 31/31 passed.
- Agent architecture policy: 45/45 passed.
- Voice / trace / Markdown regression: 17/17 passed.
- Timeout compact regression: 10/10 passed.
- Playback Chain Lock: passed.
- Native disclosure classes passed an Android-like `javac` stub compilation.
- Full Gradle compile could not run in this container because the wrapper still attempts to resolve `services.gradle.org`.
