# V92.9.2 Technical Spec

- Appearance state: `ui/AppearanceSystem.java`, persisted in `xingyu_ui_settings` (keys unchanged).
- Runtime palette/materials: `ui/Ui.java`; new `segmentedSurface`, `playerControlSurface`, `playerControlIconColor` are theme-aware primitives.
- Album-aware Home current-track material: `ui/FluidTrackHaloDrawable.java`, separate dark/light shader branches.
- Recommendation material: `ui/RecommendationGlassDrawable.java`, separate dark/light shader branches.
- Player/context orchestration and semantic micro-interactions: `MainActivity.java`.
- Existing semantic timing/reduced motion: `ui/SpringMotion.java`.
- Root Tab state/transition remains the V92.9.1 implementation in `MainActivity.java`.
- Android: Java 17, AGP 9.2.1, Gradle 9.5.0, compile/target 36, min 26.
- No new third-party motion/theme dependency; no database or playback URL migration.
