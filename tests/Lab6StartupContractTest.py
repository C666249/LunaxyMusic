from pathlib import Path

root = Path(__file__).resolve().parents[1]
activity = (root / 'app/src/main/java/com/xingyu/music/MainActivity.java').read_text(encoding='utf-8')

# Show home without an application logo or a timed startup gate.
assert 'startupLogo' not in activity
assert 'getSplashScreen().setOnExitAnimationListener(splashView -> splashView.remove())' in activity
theme = (root / 'app/src/main/res/values-v31/themes.xml').read_text(encoding='utf-8')
assert '@drawable/launch_empty' in theme and '@drawable/icon_stardust' not in theme

# Hydrating history and finishing the splash are both independent of binding playback.
assert 'connectRuntimeServices();\n                bootstrapLibraryAndFirstPage();' in activity
assert 'libraryQuickIo, generation, store::history' in activity
assert 'io, generation, store::playlists' in activity
assert 'status.setDone(true)' not in activity.split('private void populateHomeRecentSection()', 1)[1].split('private void maybeStartOnboarding()', 1)[0]
