# Lunaxy Ambient 0.1 — independent native UI experiment

- Baseline: Stable V181, 0d7c00f32d61e11edea1614ba817b3b56a6bbdeb.
- Only `experiment-cover-ambient-ui`: no merge or stable release; separate package `com.xingyu.music.ambient`, no stable in-app updater. Debug APK is an experimental artifact, not a stable upgrade.
- Existing Java playback service, session store, learning system and complete playback chain lock remain unchanged. New native Activity and layout, local library import, search, actual Media3 playback, queue controls, continuously drifting palette based on embedded cover; no starfield, no decorative control frames.
- Shared element: four real views stay mounted (cover, title, artist, playback glyph), all move via one interruptible timing value. Reduced motion bypass, foreground-only background rendering. Selection is direct; header can be dragged down and rolled back if released early.
- This first visual experiment tests local/authorized audio only. It does not grant commercial catalogue access, invoke external audio sources during tests, transfer old profile data, or claim full UI feature parity. Additional online functions and legacy Agent screens are not yet exposed by this new Activity.
- CI tests synthesize two independent pure tones plus colored fixture artwork, confirm real media timing/control and shared element identity. No third-party music downloads.
