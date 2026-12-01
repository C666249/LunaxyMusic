"""V119 focused contracts: default deep perspective, gestures, API key help and export identity."""
from pathlib import Path
from v119_mainactivity_guard import verify_main_activity_v119
import hashlib, json, re
root = Path(__file__).resolve().parents[1]
radio = (root/'app/src/main/java/com/xingyu/music/ui/PrivateRadioDeckView.java').read_text()
mainpath = root/'app/src/main/java/com/xingyu/music/MainActivity.java'
main = mainpath.read_text()
b = (root/'app/build.gradle.kts').read_text()
channel = 'Beta' if 'Beta' in root.name else 'Stable'
suffix = channel.lower()
code = 1191 if channel == 'Beta' else 1192
expectedid = 'com.xingyu.music.beta1' if channel == 'Beta' else 'com.xingyu.music'
checks = {
  'correct channel': f'applicationId = "{expectedid}"' in b and f'versionCode = {code}' in b and f'versionName = "119-{suffix}"' in b,
  'APK debug artifact name': f'LunaxyMusic-V119-{channel}-debug.apk' in b and 'LunaxyMusic-V117-' not in b,
  'APK release artifact name': f'LunaxyMusic-V119-{channel}-release.apk' in b,
  '4 original modes': all(f'MODE_{m} = {i}' in radio for i,m in enumerate(('REVEAL','CUBE','SPACE','DEEP_CUBE'))),
  '4 picker entries': len(re.findall(r'body.addView\(modeChoice\(',radio)) == 4,
  'deep cube default on V119 new preference': 'transition_mode_v119' in radio and '.getInt(MODE_KEY, MODE_DEEP_CUBE)' in radio,
  'selection saved': '.edit().putInt(MODE_KEY, mode).apply()' in radio,
  'left half swipe trigger': 'gestureDownX <= getWidth() * .50f && !downOnCurrentCard(ev)' in radio,
  'card fling preserved': 'go(direction, horizontal, vx, vy)' in radio and 'computeCurrentVelocity(1000)' in radio,
  '4th cube moving seam no pop': 'setCameraDistance(dp(3900))' in radio and 'discoveryFace.setPivotX(width)' in radio and 'discoveryFace.setTranslationX(-width * (1f - p))' in radio and 'discoveryFace.bringToFront()' not in radio,
  'transport glyph actually grows (not only the tap target)': 'final int artworkDp = Math.round(size * artRatio)' in radio and 'prominent ? .86f' in radio,
  'radio prev next bigger': 'IconView.Type.PREV, 70' in radio and 'IconView.Type.NEXT, 70' in radio,
  'radio central disc shrinks while glyph enlarges': 'IconView.Type.PLAY, 66' in radio and 'LinearLayout.LayoutParams(dp(66), dp(66))' in radio and 'Ui.primaryFill(coverAccent, 33, getContext())' in radio,
  'radio favorite bigger': 'IconView.Type.HEART, 56' in radio,
  'original star layer stays fixed': 'appRoot.addView(stars' in main,
  'Agent question mark is local to model sheet': 'agentConfigHelp.setOnClickListener(v -> showAgnesKeyGuide());' in main and 'card.addView(agentConfigTitle, 0' in main,
  'help is read-only and keeps model form': 'new android.app.AlertDialog.Builder(this)' in main and 'showAgnesKeyGuide()' in main,
  'valid Agnes API platform URL': 'https://platform.agnes-ai.com/' in main and 'Intent.ACTION_VIEW' in main,
  'Keystore and Agent tool calling unchanged': verify_main_activity_v119(mainpath),
  'protected playback baseline exists': (root/'tests/playback-chain-lock.json').exists(),
  'QA build metadata matches V119': f'versionName = "119-{suffix}"' in (root/'qa/android-project/app/build.gradle.kts').read_text() and f'versionCode = {code}' in (root/'qa/android-project/app/build.gradle.kts').read_text(),
  'GitHub Actions artifact name matches V119': f'LunaxyMusic-V119-{channel}-debug-APK' in (root/'.github/workflows/build-agent-apk.yml').read_text(),
}
for label,passed in checks.items(): assert passed, label
print('PASS V119', len(checks), channel, 'targeted contracts')
