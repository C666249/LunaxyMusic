# Lunaxy Music V140 — Wake/Overlay Continuity Repair

- Base: V139 Beta / Stable (not interchangeable).
- Preserved V138 voice capture, MFCC extraction, DTW thresholds, trained templates, and successful foreground transcription.
- Added throttled read-only notification diagnostics for audible candidates rejected by template match (does not change trigger acceptance).
- Wake-listener callbacks guarded by generation to prevent stale PAUSE/RESUME tasks from interfering with the new microphone owner.
- Wake-confirmed event now appears in Logcat as `LunaxyWake: PERSONAL_WAKE_MATCHED` before any overlay code; `WAKE_CANDIDATE` indicates a spoken phrase was segmented but did not match.
- After match, stop AudioRecord and await wake recorder exit before starting command dictation; no dual-recorder overlap.
- Wait for command dictation recorder release before re-arming wake listener, even when the Agent finishes immediately.
- New independent overlay-display diagnostic in Agent settings; it never sends a voice command, modifies the wake template, or holds the microphone.
- Existing global card: progress, Agent tool timeline, max 1/3 display, dismiss/cancel and re-arm remain.
- Known boundary: Agent tool execution currently needs a live MainActivity instance; if Android destroys it, error is displayed rather than false success. Real-device tests are still required.
- Diagnostic: `adb logcat -s LunaxyWake:I`.
