# Lunaxy Music V118 — V113 Deep Perspective Cube + Inertial Radio Card Deck

Baseline: V117 Beta / Stable source ZIPs. V113 animation reference was inspected separately.

- The mode picker preserves all three V117 transitions. A fourth mode `深景双面透视` is appended.
- `MODE_DEEP_CUBE = 3` reproduces V113's 2200dp camera depth and left-edge pivots, opposite 89.9-degree turns.
- Fixes the V113 midpoint glitch: does not call `bringToFront` or change child z-order during progress 0…1.
- Uses the single shared appRoot starfield (no temporary rotating starfield), no opaque parent backdrop during transition.
- The existing V117 default is unchanged (`MODE_SPACE`), and existing selected-mode preference key is preserved. Select fourth from the in-radio transition picker.
- Reduced-motion users still receive the existing instantaneous accessible transition.
- The radio-card deck now unclamps both parent clipping walls (`playerContent` and `playerFace`); individual album corners stay rounded.
- On song change, the current album leaves the whole stage with velocity-informed travel/duration, rotation and alpha fade while the next card springs forward behind it.
- Preserve up = next, down = previous; enable right = next, left = previous **on the album**; screen-edge right-swipe outside the album remains the existing queue transition.
- Late prefetch batches cannot reset an in-flight departing card; switching again invalidates stale completion callbacks.
- The existing V117 default remains SPACE; users can select `深景双面透视` as the fourth option in the picker.
- Runtime, Agent tools, playlists, existing downloads, playback core and databases are unchanged.

## QA checklist

1. Open the fourth transition from the radio animation picker; perform 10 partial drags across progress 40–60% both ways.
2. Scrub in both directions: ensure discovery queue never jumps above album artwork or swaps stacking layer mid-transition.
3. Enter/leave fully, use hardware back, then switch between all four transitions.
4. Verify background stars don't jump or restart, and queue contents preserve scroll position.
5. Test device rotation/safe area/gesture navigation and accessibility Reduce Motion.
6. Build Stable using the EXISTING Stable signing key, never uninstall the existing data-bearing Stable app.
