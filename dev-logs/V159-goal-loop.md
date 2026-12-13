# V159: native goal loop and existing-playlist continuation

## Baseline and evidence

- Lunaxy Stable 1582, commit `800f009ba10bc958c785c8ee4a8d6209d952291d`.
- Personal Agent Harness V0.2 `9e260547784876db67f0565903e10c21b6d88f28`: `runtime/engine.cjs` chooses ready effects, validates execution against host permissions, records receipts, then verifies the goal.
- Nexa Stable `0f4ade1e5cf290770893c7757df2c1216d14c1a9`: `ui/nexa-agent-goal.js` binds approval to specific targets and matches receipts to effects; `ui/nexa-agent-work.js` keeps execution state through continuation. The Android app does not ship the reference JavaScript engine.
- Red reproduction: the production V158 runtime and LibraryStore emitted search and refused create only when a matching local playlist existed. No song was added. Its old regression treated that stop as correct.

## Implementation

`AgentGoalLoop` advances ready, authorized effects from `AgentTask`, re-evaluating dependencies after native receipts. The same continuation runner is used for the playlist draft, queue/selection continuation, and an explicitly bound sleep timer. Provider function calls and strict JSON/SSE handling remain in the existing model loop. The native runner must never exceed dispatch budget, repeat a write after uncertainty, guess a target, or create extra permissions. It pauses for a live choice or unknown effect rather than fabricating progress.

The themed playlist path supports creating a new list, using a unique matching local list, or asking for a target among multiple matching local lists. Source selection and original target are compared again at submission. Exact recording identity and ordered list content are read independently; a read can prove an already-satisfied effect without a fictitious write event. The already-present tracks and existing order remain unchanged. Real progress and terminal summary use these receipts. Explicit new-only stays new-only. Imported lists are not silently modified by this create/reuse route.

After restart, completed effects with durable proof can be audited against the same native object. An expired picker is not recovered as permission; if selection is no longer safe, the user must reselect. If a playlist write acknowledgement is lost, one bounded native read can resolve it only when the exact ID, name, creation stamp, ordered target and write-ahead proof all agree. A lost or unknown write is not replayed. This is not a background service that continues executing while the app is closed.

## Validation

- The behavior fixtures exercise real runtime, native registry, proof and LibraryStore persistence with simulated endpoint and catalog data. They cover existing IDs, duplicate/no-op, simultaneous target changes, name ambiguity, no writes before confirmation, denied scope, restart readback, queue + verified timer, and incomplete native protocol frames.
- The Android 16 acceptance fixture exercises the built-in suggestion chip, glass picker, real MainActivity write path and new LibraryStore readback on a disposable emulator. It tests the same stored playlist ID, exact order, no duplicate writes, and unchanged playback. See the [initial full Android run](https://github.com/C666249/LunaxyMusic/actions/runs/49067645600), the [subsequent emulator host crash and retry](https://github.com/C666249/LunaxyMusic/actions/runs/49068012251), and the [focused rerun on the final app code](https://github.com/C666249/LunaxyMusic/actions/runs/49068938892).
- Real account-backed DeepSeek/Agnes, production music catalog availability, and the user's physical phone are separate checks; an offline mock cannot establish those behaviors.

Implementation was delegated in Dot cloud to GPT-6.3 Astra (Max). Integration, Android acceptance and release gates were independently checked in Dot cloud; no user desktop was needed.
