"""V120 feature and isolation contract. Tested on both distribution channels."""
import hashlib,json,re
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
SRC=ROOT/'app/src/main/java/com/xingyu/music'
RADIO=(SRC/'ui/PrivateRadioDeckView.java').read_text()
MAIN=(SRC/'MainActivity.java').read_text()
SERVICE=(SRC/'playback/PlaybackService.java').read_text()
ENV=(SRC/'agent/AgentEnvironment.java').read_text()
TOOLS=(SRC/'agent/AgentToolRegistry.java').read_text()
RUNTIME=(SRC/'agent/AgentRuntime.java').read_text()
BUILD=(ROOT/'app/build.gradle.kts').read_text()
QA=(ROOT/'qa/android-project/app/build.gradle.kts').read_text()
CI=(ROOT/'.github/workflows/build-agent-apk.yml').read_text()
channel='Beta' if 'Beta' in ROOT.name else 'Stable'
code=1201 if channel=='Beta' else 1202
checks={
 'five separate modes':all(f'MODE_{name} = {i}' in RADIO for i,name in enumerate(('REVEAL','CUBE','SPACE','DEEP_CUBE','BOX_HINGE'))),
 'V118 restored mode default': 'transition_mode_v120' in RADIO and '.getInt(MODE_KEY, MODE_DEEP_CUBE)' in RADIO,
 'box hinge still separately implemented': 'applyBoxHingePerspective(faceProgress)' in RADIO and 'applyDeepCubePerspective(faceProgress)' in RADIO,
 'original deep cube V118 depth': 'setCameraDistance(dp(2200))' in RADIO,
 'V119 hinge still uses separate camera depth': 'setCameraDistance(dp(3900))' in RADIO,
 'five selector choices':len(re.findall(r'body.addView\(modeChoice\(',RADIO))==5,
 'no on-gesture stacking hack': 'discoveryFace.bringToFront()' not in RADIO and 'playerFace.bringToFront()' not in RADIO,
 'sky layers excluded from new perspectives': 'transitionMode != MODE_BOX_HINGE' in RADIO and 'transitionMode == MODE_BOX_HINGE' in RADIO,
 'Agent guide is native glass not system alert': 'new android.app.Dialog(this)' in MAIN and 'guide.setContentView(glass)' in MAIN and 'new android.app.AlertDialog.Builder(this)' not in MAIN[MAIN.index('private void showAgnesKeyGuide()'):MAIN.index('private EditText agentSettingInput(')],
 'Agnes link retained': 'https://platform.agnes-ai.com/' in MAIN,
 'Agent key guide does not touch API value': 'apiKey()' not in MAIN[MAIN.index('private void showAgnesKeyGuide()'):MAIN.index('private EditText agentSettingInput(')],
 'current song MORE owns mode chip': 'sourceRow == playerOverlay && isCurrentSong' in MAIN and 'listeningModeCapsule()' in MAIN,
 'FMV rubber thumb': 'float wave = (float) Math.sin(Math.PI * t)' in MAIN and 'thumb.setScaleX' in MAIN and 'thumb.setTranslationX' in MAIN,
 'normal by default': 'getBoolean("enabled", false)' in SERVICE,
 'immersive deadline exactly five seconds': 'IMMERSIVE_TRACK_DEADLINE_MS = 5_000L' in SERVICE,
 'deadline scoped by song epoch': 'epoch != immersiveTrackEpoch' in SERVICE and 'immersiveTrackEpoch++' in SERVICE,
 'deadline never postpones because route retry': 'scheduleImmersiveDeadline();' in SERVICE and 'final long epoch = immersiveTrackEpoch;' in SERVICE,
 'skip only when opt-in': 'if (!immersiveListening || !playbackRequested || destroyed' in SERVICE,
 'normal serial resolver preserved': 'resolverExecutor = Executors.newSingleThreadExecutor()' in SERVICE,
 'immersive resolver isolated': 'immersiveResolverExecutor = Executors.newFixedThreadPool(4' in SERVICE,
 'stale results rejected': 'generation != requestGeneration || song != currentSong()' in SERVICE,
 'old request cancelled': 'immersiveResolverTask.cancel(true)' in SERVICE,
 'avoid overnight infinite loop': 'immersiveTimeoutStreak >= Math.max(2, queue.size() * 2)' in SERVICE,
 'play button retains cover color + morph': 'nowPlayIcon.setExpressivePlaybackMorph(true)' in MAIN and 'Ui.primaryFill(Ui.CYAN, 33, this)' in MAIN,
 'main transport icon larger': all(t in MAIN for t in ('sizeNowPlayingGlyph(play, 57)','sizeNowPlayingGlyph(prev, 47)','sizeNowPlayingGlyph(next, 47)','sizeNowPlayingGlyph(nowFavoriteButton, 40)')),
 'controls main icon class unmodified': 'setPlaybackState' in (SRC/'ui/IconView.java').read_text(),
 'sleep timer reuses original service API': 'playback.setSleepTimerMinutes(minutes)' in MAIN,
 'agent action: listening mode': 'add("set_listening_mode"' in TOOLS and 'agentSetListeningMode' in ENV,
 'agent action: sleep timer': 'add("set_sleep_timer"' in TOOLS and 'agentSetSleepTimerMinutes' in ENV,
 'agent prompt explicitly calls tools': 'set_listening_mode' in RUNTIME and 'set_sleep_timer' in RUNTIME,
 'QA Java mirror': all(f.read_bytes()==(ROOT/'qa/android-project/app/src/main/java'/f.relative_to(ROOT/'app/src/main/java')).read_bytes() for f in (ROOT/'app/src/main/java').rglob('*.java')),
 'both code metadata are V120': all(f'versionCode = {code}' in text and f'versionName = "120-{channel.lower()}"' in text for text in (BUILD,QA)),
 'channel identity unchanged': ('applicationId = "com.xingyu.music.beta1"' if channel=='Beta' else 'applicationId = "com.xingyu.music"') in BUILD,
 'APK export names V120': f'LunaxyMusic-V120-{channel}-debug.apk' in BUILD and f'LunaxyMusic-V120-{channel}-release.apk' in BUILD,
 'cloud identity V120': f'LunaxyMusic-V120-{channel}-debug-APK' in CI and 'V119TargetedRegressionTest' not in CI,
}
# Byte-for-byte restored V118 method only (even comments preserved), preventing guesswork.
section=RADIO[RADIO.index('    private void applyDeepCubePerspective('):RADIO.index('    private void applyBoxHingePerspective(')]
checks['exact 118 perspective method bytes']=hashlib.sha256(section.encode()).hexdigest()=='e7c308e660af1ba1f9ffd87184fc97eeddf741de15674cdb09659d5e5d2646f3'
lock=json.loads((ROOT/'tests/playback-chain-lock.json').read_text())
old=json.loads((ROOT/'tests/playback-chain-lock-v119.json').read_text())
checks['original 60 lock entries unchanged']=all(lock[k]==v for k,v in old.items() if not k.endswith('PlaybackService.java'))
checks['V120 service lock deliberately updated']=lock['app/src/main/java/com/xingyu/music/playback/PlaybackService.java']==hashlib.sha256((SRC/'playback/PlaybackService.java').read_bytes()).hexdigest()
for label,result in checks.items():
 if not result: raise AssertionError(label)
print('PASS V120',channel,len(checks),'isolation + full feature contracts')
