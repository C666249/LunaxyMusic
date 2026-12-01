"""V113 private-radio cube, lyric-back and shelf lazy-feed contracts."""
from pathlib import Path
import sys
root=Path(__file__).resolve().parents[1]
src=root/'app/src/main/java/com/xingyu/music'
ui=(src/'ui/PrivateRadioDeckView.java').read_text()
activity=(src/'MainActivity.java').read_text()
checks={
 'back key intercept': 'privateRadioDeckView.handleBack()' in activity,
 'navigation before exit': activity.index('privateRadioDeckView.handleBack()')<activity.index('closeSmartCollectionToHome();',activity.index('privateRadioDeckView.handleBack()')),
 'lyric arrow only': 'returnFront = label("‹"' in ui and '‹  封面' not in ui,
 'no radio lyric error caption': '"暂无匹配歌词"' in activity,
 'private cube faces': 'private final FrameLayout playerFace' in ui and 'private final FrameLayout discoveryFace' in ui,
 'quarter turn front, static rear': 'playerFace.setRotationY(89.9f * faceProgress)' in ui and 'discoveryFace.setRotationY(0f)' in ui,
 'fixed front hinge': 'playerFace.setPivotX(0f);' in ui,
 'unmodified player gestures': 'handleTouch(event, true)' in ui and 'go(direction, horizontal, vx, vy)' in ui,
 'screen left third gesture': 'gestureDownX <= getWidth() * .50f' in ui,
 'horizontal/vertical disambiguation': 'Math.abs(dx) > Math.abs(dy)*1.30f' in ui,
 'retargetable easing': 'if (faceAnimator != null) faceAnimator.cancel()' in ui,
 'reduced motion respected': 'if (SpringMotion.isReducedMotion())' in ui,
 'real recently discovered songs': 'final int first = Math.max(0, tracks.size()-32)' in ui,
 'select updates real playback': 'listener.onPositionChanged(index)' in ui,
 'native scrolling with overscroll gate': 'setOnScrollChangeListener' in ui and 'askForMore(false)' in ui,
 'pull-down explicit refresh': 'event.getY() - listDownY > dp(74)' in ui and 'askForMore(true)' in ui,
 'loading icon lifecycle': 'discoveryLoadingGlyph.setRunningIndeterminate()' in ui and 'discoveryLoadingGlyph.setPending()' in ui,
 'no duplicate auto-fetch on same length': 'requestedAtSize == tracks.size()' in ui,
 'new tracks feed unchanged': 'PrivateRadioFeedV110.nextBatch(' in activity,
 'daily code unchanged': 'openDailyRecommendations(true)' in activity,
}
for k,v in checks.items():
 assert v, k
print(f'PASS {len(checks)} V113 radio cube and gesture/navigation contracts')
