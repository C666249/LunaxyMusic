# V162 candidate testing

Source: official V161 Stable, commit `6e504a601fc61aca61d74af4c3469a3248106d2e`. Three feature implementations were independently developed and then integrated in one candidate. Native task and tool boundaries remain authoritative; neither model prose nor a UI drawing is evidence of a write.

| Flow | Android checks |
| --- | --- |
| Playlist then timer | Real composer, picker, no pre-confirmation write, same local playlist ID, selected membership and order, timer failure and continuation, actual PlaybackService timer readback, no duplicate playlist writes. |
| Queue preview | Real glass sheet, ambiguous anchor selection, cancel/reorder gestures, no write until apply, persisted ordering, cancellation and queue change, clear single insert without an unnecessary panel. |
| Recommendation feedback | Real recommendation card, exact track/context, applied and consumed one-shot rule, persisted scope edits and preference removal, playback/library unchanged. |

Android 16 runs the APK and uses fixture catalog signals / staged failure injection for deterministic acceptance. It does not certify a live provider or a physical handset. The QA branch must match the release candidate source tree. Release must keep the fixed signature and current Stable update protocol.
