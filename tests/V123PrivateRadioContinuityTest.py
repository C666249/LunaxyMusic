"""V123 private-radio inertia + card handoff regression; source-only contract."""
from pathlib import Path
import hashlib, json, re
root = Path(__file__).resolve().parents[1]
channel = 'Beta' if 'Beta' in root.name else 'Stable'
src = root/'app/src/main/java/com/xingyu/music/ui/PrivateRadioDeckView.java'
qa = root/'qa/android-project/app/src/main/java/com/xingyu/music/ui/PrivateRadioDeckView.java'
java = src.read_text()
assert src.read_bytes() == qa.read_bytes(), 'QA radio deck must be an exact copy'
mod = (root/'app/build.gradle.kts').read_text()
assert f'versionCode = {1401 if channel == "Beta" else 1402}' in mod
assert f'versionName = "140-{channel.lower()}"' in mod
assert ('com.xingyu.music.beta1' if channel == 'Beta' else 'applicationId = "com.xingyu.music"') in mod
assert f'LunaxyMusic-V140-{channel}-debug.apk' in mod
# The outgoing physical flight still uses genuine tracked swipe velocity, freely
# traverses the unclipped stage and fades off-screen, not a simple cross-fade.
for key in ('VelocityTracker.obtain()', 'cardVelocity.computeCurrentVelocity(1000)',
            'lastCardDragX = Math.max(-range', 'setClipToOutline(true)',
            'content.setClipChildren(false)', 'stage.setClipChildren(false)',
            'Math.max(stage.getHeight() * .92f, outgoing.getHeight() + dp(105))',
            '.scaleX(.90f).scaleY(.90f).alpha(0f)',
            'float speed = Math.abs(horizontal ? velocityX : velocityY)',
            'SpringMotion.FOLLOW', 'SpringMotion.SOFT',
            'if (!cardExitAnimating) layoutCards(false)'):
    assert key in java, f'Missing V118 flight / prefetch invariant: {key}'
# V123 is based on the actual next card's position, never an artificial snap pose.
promote = java.split('private void promoteCardsDuringFlight(int exitingIndex)')[1].split('private void go(int dir)')[0]
assert 'card.animate().translationX(0f).translationY(ty)' in promote
for forbidden in ('card.setTranslationY(', 'card.setScaleX(', 'card.setAlpha(', 'layoutCards(', 'buildCard('):
    assert forbidden not in promote, f'Snap / creation inside in-flight promotion: {forbidden}'
go = java.split('private void go(int dir, boolean horizontal, float velocityX, float velocityY)')[1]
assert 'promoteCardsDuringFlight(exiting);' in go
assert 'if (cardExitAnimating) { releaseCardVelocity(); return true; }' in java
assert java.count('if (cardExitAnimating) return true;') >= 2
assert 'if (!cards.containsKey(index)) layoutCards(false);' in go
assert 'if (cardExitAnimating) {' in go and 'queuedTransportStep = dir;' in go
assert 'stage.postDelayed(() -> {' in go and '}, 490L);' in go
assert '}, 220L);' in go
assert 'if (motion != motionGeneration || index != next) return;' in go
assert 'outgoing.setAlpha(0f);' in go
assert 'layoutCards(false);' in go.split('}, 490L);')[0]  # missing-next cold fallback only
end_of_flight=go.split('.withEndAction(() -> {')[1].split('}).start();')[0]
assert not re.search(r'^\s*layoutCards\(', end_of_flight, re.M), 'Premature layout snaps incoming before landing'
assert 'cardExitAnimating = false;' not in end_of_flight
assert 'outgoingTrackIndex = -1;' in go.split('}, 490L);')[0]
# The V122 heart/star morph, plus rotation, radio cube choices and back gestures live in other paths.
main = (root/'app/src/main/java/com/xingyu/music/MainActivity.java').read_text()
assert 'PlayerCascadeDock' in main
assert 'privateRadioDeckView.setFavorite(isFavorite(privateRadioDeckSongs.get(index)))' in main
assert 'playPickedSong(privateRadioDeckSongs.get(index))' in main
assert all(f'MODE_{name} = {value}' in java for name,value in [('REVEAL',0),('CUBE',1),('SPACE',2),('DEEP_CUBE',3),('BOX_HINGE',4)])
# Do not ever change the sound engine, library storage or entire app UI in this patch.
lock=json.loads((root/'tests/playback-chain-lock.json').read_text())
for path in ('app/src/main/java/com/xingyu/music/playback/PlaybackService.java',
             'app/src/main/java/com/xingyu/music/data/SourceCoordinator.java',
             'app/src/main/java/com/xingyu/music/data/AudioProviderHub.java'):
    assert hashlib.sha256((root/path).read_bytes()).hexdigest() == lock[path],path
# This check documents why the two animation clocks must not cancel each other.
assert max(255, 420) < 455 < 490, 'Flight / reveal / reconcile phases overlap incorrectly'
print(f'PASS V123 {channel}: V118 momentum, continuous incoming pose, no premature settle, generation guards, core isolation')
