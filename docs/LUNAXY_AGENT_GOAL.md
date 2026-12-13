# Lunaxy Agent: evidence-driven execution goal

Stable baseline: `800f009ba10bc958c785c8ee4a8d6209d952291d` (1582).
Design references (read-only): Personal Agent Harness V0.2 `9e260547784876db67f0565903e10c21b6d88f28`; Nexa Stable `0f4ade1e5cf290770893c7757df2c1216d14c1a9`.

## User-facing invariant

Do not confuse "this tool did not write" with "this goal is unsatisfied." Read genuine domain state, accept already-satisfied prerequisites without creating duplicates, and continue the rest of the authorized objective. Stop at verified completion or a concrete blocker, cancellation, user choice, or exhausted bounded budget. Do not claim a write when only state was observed.

For the reported V158 screen, after the user picked a track, an existing exact-name playlist caused the native create branch to stop, leaving the add and readback unexecuted. The acceptance path must use the real home suggestion and frosted native chooser and prove same stored target ID, exact chosen track identities, unchanged earlier contents and playback, and successful final readback. Repeating the same outcome should not write again. Multiple plausible targets must never be resolved by guessing; explicit new-only cannot be silently interpreted as permission to modify an existing list.

## Contract

- Native tool calling and complete provider frames. Prose never authorizes writing or supplies success evidence.
- Separate user objective, permitted effects, and verified domain receipts; maintain task-scoped stable identities across choices and continuation.
- Reconcile current state before effects; on uncertain write, read state instead of blindly replaying. Never expand write scope or bypass cancellation.
- Determine whether remaining goals can advance, not whether all proposed tool calls succeeded. Surface real progress only.
- Run behavior tests through the native runtime and Android entry point, and preserve the existing fixed-signature update and playback path. Separate real Android checks, simulated provider fixtures, production release verification, and physical/live-provider testing in any report.
