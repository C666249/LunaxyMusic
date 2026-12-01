# RELEASE NOTES — Lunaxy Music V92.9.21

## Scope

UI Motion-only refinement on top of V92.9.20. Playback resolution, provider routing, queue business logic, downloads, recommendation, Library persistence and data formats are intentionally unchanged.

## Unified bottom-Sheet motion

All bottom-origin Sheets routed through `presentModal(...)` / `presentFractionModal(...)` now share one entrance choreography: visible slow start → faster middle → deceleration → very small overrun → short rebound → exact settle. The shared reveal is ~620ms, reducing the rebound amplitude/time from the prior queue-only motion while keeping the motion readable.

This applies to the playback queue, engine matrix, appearance/settings Sheets, recommendation style/composition Sheets, search diagnostics, local music review, system sound/ringtone tools, desktop lyric settings, download center/detail, playlist manager/merge/search/manual-order/batch/add-song Sheets, sleep timer, Starfield Studio, lyric style/color Sheets, and generic bottom option/message Sheets used by song/playlist/import actions. Centered input dialogs remain centered and are not converted.

Direct drag on the Sheet grab zone still cancels the autonomous reveal immediately and hands presentation to the finger. Ordinary `View` tags are used; no framework keyed-tag crash path is reintroduced.

## Favorite ripple visibility fix

The previous eight tiny particle child Views could be visually lost under the surrounding player/control hierarchy. Favorite feedback is now rendered on one full-screen, high-Z drawing layer above the app surface. Exactly eight particles leave the heart edge along 45° compass directions. They move quickly during the first half, coast outward more slowly, then fade only during the latter half (~900ms total), producing a visible ripple-like expansion instead of a flash or invisible burst. The inside→outside heart fill remains unchanged; Reduced Motion still suppresses the particle layer.

## Identity

- Stable: `com.xingyu.music` · `92.9.21` · versionCode `1006`
- Beta: `com.xingyu.music.beta1` · `92.9.21-beta68` · versionCode `1007`
- No data migration.
