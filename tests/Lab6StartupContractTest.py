from pathlib import Path
import re

root = Path(__file__).resolve().parents[1]
activity = (root / 'app/src/main/java/com/xingyu/music/MainActivity.java').read_text(encoding='utf-8')

# An OEM can omit the splash exit callback. Home and playback still need to be usable.
assert 'startupRevealWatchdog = this::forceStartupReveal' in activity
assert 'main.removeCallbacks(startupRevealWatchdog)' in activity
assert re.search(r'main.postDelayed\(startupRevealWatchdog, \d+L\)', activity)

# Hydrating history and finishing the splash are both independent of binding playback.
assert 'connectRuntimeServices();\n                bootstrapLibraryAndFirstPage();' in activity
continuation = activity.split('private void continueAfterStartupScene()', 1)[1].split('private void ', 1)[0]
assert 'connectRuntimeServices' not in continuation
