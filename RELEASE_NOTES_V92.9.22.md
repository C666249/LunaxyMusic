# RELEASE NOTES — Lunaxy Music V92.9.22

## Scope

Presentation/Motion refinement on top of V92.9.21. Playback resolution, provider routing, queue business logic, downloads, recommendations, Library persistence, Voice and data formats are intentionally unchanged.

## Home 最近播放：FMV-STATUS-001

The cold-start Recent Played placeholder no longer uses the previous twin-arrow orbital spinner. It now uses a native Android implementation of Fluid Motion Vault `FMV-STATUS-001 · Lifecycle Status Morph`.

The center mark is one persistent object instead of unrelated loading/success icons. During Library bootstrap it shows an indeterminate progress arc using the Vault's ~0.68 circumference / ~1100ms travel semantics. When local history resolves, that same circle stops autonomous travel, becomes the terminal ring and traces a check in place. After the completion mark has become readable, the existing Recent Played circular reveal grows from the same center/circumference into the resolved content.

The reusable `LifecycleStatusView` also implements pending, determinate running, failed and cancelled states; progress is clamped to 0..1, new states cancel stale animators, Reduced Motion removes continuous travel, and assistive technology receives one semantic status string rather than decorative sub-parts.

No React/DOM implementation is copied into the Android project; only the Motion DNA/acceptance behavior is translated to native Canvas/ValueAnimator primitives.

## Full Player：更明显的 Play ↔ Pause 同体 Morph

The main filled Play/Pause control remains the same stateful `IconView`, so playback snapshots still update one continuous geometry rather than replacing View instances. V92.9.22 adds a Full-Player-only expressive mode: the play triangle softly pinches, its two material pieces separate through the midpoint, then relax into rounded pause bars. The reverse path naturally merges the bars back into Play.

A dedicated ~360ms full-distance primary-transport token makes the transformation readable without slowing Mini Player/compact controls. Rapid repeated taps cancel the old target and continue from the current drawn geometry; no animation queue is introduced. Reduced Motion keeps the semantic state change but skips the stronger fluid deformation.

## Identity

- Stable: `com.xingyu.music` · `92.9.22` · versionCode `1008`
- Beta: `com.xingyu.music.beta1` · `92.9.22-beta69` · versionCode `1009`
- No data migration.
