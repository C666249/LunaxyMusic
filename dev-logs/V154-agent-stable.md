# Lunaxy Agent V154 / 1542

The V153 replay showed a genuinely incorrect queue: the model's `next` parameter moved the song to the next slot even though the user specified upcoming #3. The same incorrect parameter supplied both execution and success checks. V154 resolves user coordinates against the fresh, locally read queue, preserves the current song and ordered batch, and compares the resulting native queue with the planned placement. Absolute displayed index, final index, and position relative to the current track are distinct. Stale queue, cursor or play-mode changes are rejected; shuffle/single-repeat do not silently turn into sequential playback.

Nexa's native-ID, gated-choice flow inspired a dedicated Lunaxy choice form. Its options are real song/queue references, not free-text model-generated buttons. Changes remain pending until confirmation; late taps, cancellation and replaced lists cannot authorize a write. A verified anchor choice can continue an explicitly requested remaining timer step. The Android panel docks above the composer and uses Lunaxy's updater lens/frosted fallback with sharp foreground controls. It does not alter the updater, playback core, Stable signing permissions, data keys, or the existing two-finger transition.

## Repeatable regression

- `tests/AgentQueueIntentAndPositionTest.py` runs the specialized V154 JVM behavior cases and the existing V152–153 gates before the Stable builder runs.
- 123 V154 queue assertions and an independent oracle over 20,286 reachable three-song batch combinations cover positions, closed-loop verification, ordering, already queued songs, play mode/cursor, ambiguity, duplicate taps, stale targets and undo. Replays use the real production runtime/registry and simulated model transport. They are not claims about any live provider.
- `tests/android154/Queue154Instrumentation.java` and `tests/android/V154ChoiceInstrumentation.java` are optional, standalone Android test APK runners for a disposable emulator only. They are not built into the released application.

To repeat the Android instrumentation: with Build Tools 36.0.0, JDK 25 and a fresh booted AVD, run `./gradlew :app:assembleDebug`, then `bash tests/android/run-v154-acceptance.sh emulator-5554 /tmp/lunaxy-accept`. The runner checks the serial and hardware, refuses to overwrite an installed Lunaxy, and signs the test APKs with the local debug key. Logs and card screenshots go to the requested output directory.
