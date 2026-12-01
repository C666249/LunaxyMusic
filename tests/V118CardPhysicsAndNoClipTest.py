"""V118: unclipped card deck, directional inertial flights and isolation from queue gesture."""
from pathlib import Path
r=Path(__file__).resolve().parents[1]
u=(r/'app/src/main/java/com/xingyu/music/ui/PrivateRadioDeckView.java').read_text()
b=(r/'app/build.gradle.kts').read_text()
checks = {
  'unchanged audio core': (r/'app/src/main/java/com/xingyu/music/playback/PlaybackService.java').exists() or (r/'app/src/main/java/com/xingyu/music/service/PlaybackService.java').exists(),
  'parent unclipped': 'content.setClipChildren(false)' in u and 'playerFace.setClipChildren(false)' in u,
  'padding unclipped': 'content.setClipToPadding(false)' in u and 'playerFace.setClipToPadding(false)' in u,
  'album corner preserved': 'card.setClipToOutline(true)' in u,
  'no fixed 120dp wall': 'Math.min(dp(120),d*.55f)' not in u,
  'velocity-aware drag': 'VelocityTracker.obtain()' in u and 'computeCurrentVelocity(1000)' in u,
  'vertical and horizontal gestures': 'go(direction, horizontal, vx, vy)' in u,
  'queue edge gesture protected': '!downOnCurrentCard(ev)' in u,
  'full flight distance': 'Math.max(stage.getHeight() * .92f, outgoing.getHeight() + dp(105))' in u,
  'card fade and spring': '.scaleX(.90f).scaleY(.90f).alpha(0f)' in u and 'SpringMotion.SOFT' in u,
  'prefetch cannot snap exiting card': 'if (!cardExitAnimating) layoutCards(false)' in u,
  'completion callbacks generation protected': 'if (motion != motionGeneration) return;' in u,
  'old transition modes kept': all(f'MODE_{n} = {i}' in u for i,n in enumerate(['REVEAL','CUBE','SPACE','DEEP_CUBE'])),
  'version channel': ('versionName = "119-' in b and 'versionCode = 119' in b),
}
for name,ok in checks.items():
 if not ok: raise AssertionError(name)
print('PASS V118',len(checks),'card/3D contracts')
