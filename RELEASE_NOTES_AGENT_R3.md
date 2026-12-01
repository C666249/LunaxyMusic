# Lunaxy Agent R3 — MainActivity recognizer lifecycle compile fix

## Fix

Android Studio real `compileDebugJavaWithJavac` exposed a missed lifecycle symbol in R2:

`MainActivity.onDestroy()` called `destroyAgentRecognizer()`, but the method had not been implemented after the foreground voice recognizer was refactored into `AgentSpeechRecognizer`.

R3 adds the missing lifecycle method and makes it do the full safe cleanup:

- increment `agentVoiceGeneration` so any pending 260 ms recognizer-start callback becomes stale;
- call `cancelAgentSpeechSession(true)` so an active `SpeechRecognizer` is cancelled/destroyed;
- resume the background wake-listener handoff when foreground dictation had paused it, preventing “露娜希” from remaining silently paused after Activity recreation.

No playback-chain method was changed. Stable and Beta are patched in lockstep.

## Validation

- all Python regression tests: PASS (27/27)
- Agent architecture policy: PASS (31 checks)
- Agent voice / trace / Markdown regression: PASS (15 checks)
- playback-chain lock: included in the full regression suite and remains PASS
- local Android Gradle compile cannot be completed in this container because the Gradle 9.5.0 distribution host cannot be resolved; the reported Android Studio error itself is addressed directly at source level.

Channel: Beta69
