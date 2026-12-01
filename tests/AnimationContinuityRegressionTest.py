"""Guard ownership and startup ordering; runtime frame checks live in AnimationInstrumentation."""
import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
MAIN = (ROOT / 'app/src/main/java/com/xingyu/music/MainActivity.java').read_text(encoding='utf-8')

def method(name):
    start = re.search(r'(?:private|public)\s+(?:static\s+)?(?:void|View)\s+' + name + r'\(', MAIN).start()
    start = MAIN.index('{', start)
    depth = 1
    end = start + 1
    while depth:
        depth += (MAIN[end] == '{') - (MAIN[end] == '}')
        end += 1
    return MAIN[start:end]

class AnimationContinuityTest(unittest.TestCase):
    def test_home_is_mounted_before_library_hydration(self):
        boot = method('bootstrapLibraryAndFirstPage')
        create = MAIN.split('@Override protected void onCreate(Bundle savedInstanceState)')[1].split('private void scheduleRuntimeInitializationAfterFirstFrame')[0]
        self.assertLess(create.index('renderTab();'), create.index('scheduleRuntimeInitializationAfterFirstFrame();'))
        self.assertLess(create.index('finishStartupScene();'), create.index('scheduleRuntimeInitializationAfterFirstFrame();'))
        self.assertNotIn('renderTab();', boot)
        self.assertIn('hydrateStartupHomeSections();', boot)

    def test_notification_entry_reuses_existing_activity(self):
        import xml.etree.ElementTree as ET
        manifest = ET.parse(ROOT / 'app/src/main/AndroidManifest.xml')
        activity = manifest.find("application/activity")
        self.assertEqual(activity.get('{http://schemas.android.com/apk/res/android}launchMode'), 'singleTask')

    def test_home_never_uses_navigation_grey_placeholder(self):
        source = MAIN.split('private boolean shouldDeferNavigationPage(')[1].split('private View deferredNavigationPage')[0]
        self.assertIn('if (targetTab == 0) return false;', source)

    def test_restore_guard_precedes_synchronous_listener_callback(self):
        callback = MAIN[MAIN.index('public void onServiceConnected'):MAIN.index('@Override public void onServiceDisconnected')]
        self.assertLess(callback.index('restoringPlaybackConnection = true'), callback.index('playback.setListener'))

    def test_no_artificial_logo_hold(self):
        self.assertNotIn('760L -', method('finishStartupScene'))

    def test_startup_has_one_timeline(self):
        finish = method('finishStartupScene')
        self.assertIn('startupRevealAnimator', finish)
        self.assertNotIn('startupComplete = true', finish)

    def test_reveal_starts_after_system_splash_handoff(self):
        self.assertIn('!systemSplashReleased', method('finishStartupScene'))
        handoff = method('configureSystemSplashExit')
        self.assertNotIn('&& !startupRevealRunning', handoff)
        self.assertLess(handoff.index('splashView.remove();'), handoff.index('finishStartupScene();'))

    def test_initial_home_cannot_be_replaced_by_navigation_placeholder(self):
        render = method('renderTab')
        self.assertRegex(render, r'boolean deferNavigation = startupComplete\s*&&')

    def test_playback_restore_cannot_rebuild_home_during_reveal(self):
        playback = method('onPlaybackChanged')
        self.assertRegex(playback, r'if \(startupComplete && !restoringPlaybackConnection && tab == 0')
        self.assertNotIn('renderTab();', playback)

    def test_store_work_runs_in_background(self):
        init = method('initializeRuntimeAfterFirstFrame')
        self.assertLess(init.index('io.submit('), init.index('V14PlaybackStateMigration.runOnce'))

    def test_source_page_has_no_residual_opacity(self):
        progress = method('applyPlaylistSharedProgress')
        self.assertNotIn('1f - .88f *', progress)
        self.assertIn('root.setAlpha(activePlaylistTransitionPush ? 0f', progress)

    def test_source_is_hidden_at_proxy_handoff(self):
        start = method('startPlaylistSharedTransition')
        self.assertIn('isolatePlaylistSourceCard(outgoing);', start)
        self.assertIn('root.setVisibility(View.INVISIBLE)', start)

if __name__ == '__main__':
    unittest.main()
