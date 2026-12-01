# V138 · Wake word enrollment and background listening repair

Baseline: user-provided V137 for this channel; no V133/V136 merge.

## Scoped changes

- Offline personal template training: start recording before prompt; live stage feedback; 3 successful captures required before saving; incomplete training never deletes existing templates.
- Training handoff: cancel foreground speech recognition without triggering its asynchronous wake RESUME, await mic release; pause wake listener before entering AudioRecord.
- Capture pipeline: 20ms frames, 120ms pre-roll, short-word-friendly voiced duration, adaptive noise gate, MIC then VOICE_RECOGNITION fallback, explicit AudioRecord failure messages.
- Background service: stop/refresh old capture on resume, delayed mic handoff, recover from a stale personal wake worker after PAUSE/RESUME.
- Exact original foreground STT/Vosk/Agnes Tool Calling, playback/DB/UI other than training remain unchanged.

## Limits and privacy

- Templates are local MFCC float arrays; audio is not uploaded or saved.
- Enrollment should be performed with system mic access enabled; Android 14+ may restrict starting a microphone foreground service from the background.
- Only simulated audio test + Java compilation of wake recorder and static source protection are possible here. Actual OEM mic + wake detection requires on-device tests.
- Keep the prior install signature for Stable in-place updates and data preservation.
