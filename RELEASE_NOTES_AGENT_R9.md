# Lunaxy Agent R9 — Conversation UI polish

R9 is intentionally UI-only and is branched from the R8/R5-frozen toolchain line.

## Changes
- The LatticeLoader execution indicator now appears inline immediately below the user prompt that triggered it; the global top status banner is removed.
- Working keeps the supplied 3x3 orbit timing and elapsed timer. Success settles all nine cells to green with a soft stagger instead of drawing a check-shaped subset.
- The execution disclosure uses Todo-style continuous height expansion/collapse plus a synchronized spring chevron rotation.
- Assistant answers are rendered cardless while user prompts remain compact right-aligned bubbles, closer to modern commercial AI chat hierarchy.
- The composer can grow to four lines and follows the on-screen keyboard instead of being covered by it. Suggestion chips collapse while the IME is open.
- The existing center Agent entry, navigation hierarchy, voice, Markdown renderer, playlist/queue tools, timeout fallback and safety gates are preserved.

## Toolchain freeze
The following R5 core files are unchanged byte-for-byte:
- AgentRuntime.java
- AgentToolRegistry.java
- AgentEnvironment.java
- AgentConfigStore.java

R9 must not change model/tool-call semantics. UI listens to runtime events only.
