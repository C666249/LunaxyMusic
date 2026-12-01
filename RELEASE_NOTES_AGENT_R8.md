# Lunaxy Agent R8 — R5 Reliability Baseline + iOS UI + Lattice Thinking

> R8 is intentionally based on R5. R6/R7 Agent execution changes are not inherited.

## Reliability boundary

The following R5 toolchain files are byte-for-byte frozen in R8:

- `agent/AgentRuntime.java` — `936702017a015491d69c240fff0dc2f2abf5301cebe76a5bf4253000a5ba1d16`
- `agent/AgentToolRegistry.java` — `d2bc21bdc281fb15fbb815b12da217b9df95b86b52bca5e17642183c35cdba88`
- `agent/AgentEnvironment.java` — `7d5c27386a6aeb67d06c96d53ed428f78f8a8b816de1bd5d2dc7009f6f48ec3b`
- `agent/AgentConfigStore.java` — `09cc3a4e5d9f1497d88295f34e5fb9ec316fa0ab708c8de20b1e98362d7d25bb`

This preserves R5's two-round tool budget, timeout/finalizer fallback, playlist/queue tools, side-effect gates and real tool-event callbacks exactly.

## Operit review

Operit's current tool architecture separates registration, execution, validation/permission, lifecycle hooks and result aggregation. R8 borrows only the observability principle: UI listens to the already-existing R5 status/tool callbacks and renders them better. R8 does **not** transplant Operit's executor, permission system, parallel scheduler, proxy tool system or protocol parser into Lunaxy.

## UI changes

- Agent is now the permanent center slot in the bottom navigation: Home / Search / Agent / Playlists / Favorites.
- Agent remains a task overlay, not a fifth root tab; the underlying root-tab/navigation state is untouched.
- Old Home tool-dock Agent shortcut removed; the center entry is reachable from every root page.
- Agent open/close motion is source-anchored to the center button with spring scale/translation and Reduced Motion fallback.
- Agent chat surface restyled toward iOS/macOS hierarchy: restrained functional glass, compact header, floating composer, softer chat bubbles, stable spacing.
- Model settings remain a child modal layer. System Back now closes the modal first and returns to the Agent chat; a second Back closes Agent.

## Supplied LatticeLoader port

`ui/LatticeLoaderView.java` is a native Android port of the supplied LatticeLoader. It preserves the supplied 3x3 orbit sequence, 108 ms step, 864 ms orbit cycle, decisecond timer, done mark and error X. It is UI-only and does not schedule or modify Agent/tool/model work.

## Validation

- `tests/*.py`: 30/30 PASS on Beta and Stable.
- `AgentR8R5ToolchainFreezeRegressionTest.py`: PASS on both channels.
- New LatticeLoader native class: isolated `javac` stub compile PASS.
- Modified Java files: delimiter/brace balance PASS.
- Full Gradle build was not completed in this container because `services.gradle.org` cannot be resolved.
