"""V108-only UI micro-adjustment; keep V107 scroll and animation behavior intact."""
from pathlib import Path
import re
root=Path(__file__).resolve().parents[1]
src=root/'app/src/main/java/com/xingyu/music/ui'
panel=(src/'AgentPanel.java').read_text(encoding='utf-8')
icon=(src/'AgentLatestJumpView.java').read_text(encoding='utf-8')
assert 'Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM' in panel
assert 'latestLp.rightMargin' not in panel
assert 'Ui.dp(context, 48), Ui.dp(context, 48)' in panel
assert 'latestLp.bottomMargin = Ui.dp(context, 144)' in panel
assert 'latestJump.animate().translationY(targetY)' in panel
assert 'scroll.smoothScrollTo(0, latestScrollY());' in panel
assert 'min(getWidth(), getHeight()) * .5f - d * 1.2f, d * 17.2f' in icon
assert '4.5f * d' in icon and '1.35f * d' in icon
assert '5.45f*d' in icon and '1.45f*d' in icon
assert 'float gathered = Math.min(1f, morph / .67f)' in icon
assert 'PathMeasure measure' in icon and 'ValueAnimator.INFINITE' in icon
for f in ('AgentPanel.java','AgentLatestJumpView.java'):
 assert (src/f).read_bytes()==(root/'qa/android-project/app/src/main/java/com/xingyu/music/ui'/f).read_bytes(), f
print('PASS V108 latest-jump centering, smaller visual, 48dp target, keyboard, animation and QA parity')
