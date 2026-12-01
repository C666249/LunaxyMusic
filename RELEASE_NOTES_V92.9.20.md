# RELEASE NOTES — Lunaxy Music V92.9.20

## Scope

This is a UI-motion hotfix on top of V92.9.19. It intentionally does **not** modify playback resolution, provider routing, queue business logic, downloads, recommendation, Library persistence or data formats.

## Queue crash fix

V92.9.19 stored the queue reveal `ValueAnimator` via `shell.setTag(android.R.id.custom, reveal)`. Android's keyed-tag API requires an application-specific resource id and rejects framework `android.R.id.*` keys, so opening the queue could throw `IllegalArgumentException` immediately.

V92.9.20 stores that animator in the shell's ordinary `View` tag (`setTag(Object)`) and retrieves/cancels it with `getTag()` when the user starts dragging. This preserves interruption handoff without the invalid keyed-tag path.

## Queue motion simplification

- Removed the extra queue/playlist glyph rotation from Mini Player and Full Player.
- The queue icon now performs only its normal touch ripple/press feedback and opens the queue immediately.
- The queue Sheet remains the single pronounced motion: ~680ms, bottom-origin growth, visible slow→fast→slow travel, slight overrun, rebound and final settle.
- A drag that begins before the reveal finishes cancels the reveal animator immediately and gives control to the finger.

## Favorite ripple

- Positive favorite feedback now emits **exactly 8** particles at 45° intervals (up, diagonals, sides, down).
- Particles originate at the heart edge rather than the center.
- Motion uses a fast initial radial propagation followed by a long decelerating tail.
- Alpha is held through the initial propagation, then fades slowly over the remaining duration (~760ms), avoiding the previous flash-and-disappear appearance.
- Random tangential drift/jitter and stagger are removed so the effect reads as one coherent ripple.
- Existing inside→outside heart fill remains unchanged. Reduced Motion still suppresses particles.

## Identity

- Stable: `com.xingyu.music` · `92.9.20` · versionCode `1004`
- Beta: `com.xingyu.music.beta1` · `92.9.20-beta67` · versionCode `1005`
- No data migration.
