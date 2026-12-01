# Lunaxy Music V119 — Stable

Strict base: V118 Stable. Changes intentionally limited to the following:

- Radio transition selector defaults to **深景双面透视** using the new V119 preference key;
  all four modes remain available, and V119 custom selection persists.
- Radio queue opening gesture accepts horizontal drags from the non-card left half of the screen
  (song title/artist and other non-artwork regions); covers retain their own card-physics gestures.
- Agent model setup screen gains a small top-right `?` to show a read-only guide and the clickable
  Agnes AI platform URL https://platform.agnes-ai.com/. Agent runtime/config save calls remain unchanged.
- Android metadata set to `versionName=119-stable`, `versionCode=1192`;
  exported debug/release APK filenames use **V119** (fixes the old V117 artifact-name bug).

Stable data: this change does not modify the application ID, local storage schema,
Keystore alias, playback service, library, agent runtime or tool registry. Keep original
Stable signing certificate and install as an update; never uninstall the installed Stable.

## V119 final visual refinement (same version)

- Fourth deep-cube mode: both faces meet at a single traveling perspective hinge;
  incoming queue is anchored by its right edge. At mid-transition both panels
  are visible side by side instead of the huge near-camera cover obscuring queue.
  Camera depth is 3900dp on both faces; no z-order / view reparenting changes.
- Radio transport and favorite controls enlarged in proportion to the existing
  seekbar; icon glyphs are scaled too (the older helper ignored its size arg).
  Main full-player controls and shapes remain exactly unchanged.

### Final visual adjustment (user reference) — playback shape & icon ratios
- The central play/pause circle is a compact **66dp** disk (previously 78dp),
  while the internal icon viewport increases from ~38dp to ~57dp; triangle
  and pause bars are optically larger relative to the outside circle.
- Previous/next remain 70dp transparent tap targets with ~53dp symbol viewports;
  the 56dp heart retains its favorite toggle, with ~42dp symbol viewport.
- The disc still uses the live cover-accent tinted `Ui.primaryFill`, now with
  matching 33dp circular radius. Playback morph, favorite fill transition and
  music-control callbacks are the ORIGINAL implementations, not replaced.
- Does not alter the main now-playing screen, Agent, persistence, or playback.
