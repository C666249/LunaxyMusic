#!/usr/bin/env python3
"""Music Intelligence 3.1 real-Java analytics, low-risk Agent bridge, and R13 freeze regression."""
from pathlib import Path
from tempfile import TemporaryDirectory
import subprocess, shutil, hashlib
root=Path(__file__).resolve().parents[1]
src=root/'app/src/main/java/com/xingyu/music'
qa=root/'qa/android-project/app/src/main/java/com/xingyu/music'
for relative in ['data/PersonalizationStore.java','data/ListeningAnalytics.java','data/ListeningAnalyticsReader.java',
                 'agent/AgentToolRegistry.java','agent/AgentEnvironment.java']:
    assert (src/relative).read_bytes()==(qa/relative).read_bytes(), f'QA mirror mismatch: {relative}'
# MainActivity's QA mirror is an archived pre-V115 snapshot. Freeze the V116 production version instead.
from v119_mainactivity_guard import verify_main_activity_v119
assert verify_main_activity_v119(src/'MainActivity.java')
assert 'super(context, "xingyu_personalization_v2.db", null, 2)' in (src/'data/PersonalizationStore.java').read_text(), 'DB version must not migrate'
assert 'listeningAnalytics(int days, int limit)' not in (src/'data/PersonalizationStore.java').read_text(), 'playback store must remain frozen'
assert 'SQLiteDatabase.OPEN_READONLY' in (src/'data/ListeningAnalyticsReader.java').read_text(), 'query must be read-only'
assert 'ListeningAnalyticsReader.read(' in (src/'MainActivity.java').read_text(), 'Agent must use isolated analytics reader'
registry=(src/'agent/AgentToolRegistry.java').read_text()
assert '"most_played".equalsIgnoreCase(mode)' in registry and 'env.agentListeningAnalysis' in registry
assert 'listening_analysis' in registry and 'unknown_without_audio_features' in registry
main=(src/'MainActivity.java').read_text()
assert '@Override public JSONObject agentListeningAnalysis' in main
assert 'user_named_playlist_not_audio_verified' in main
assert 'unknown_without_verified_audio_features' in main
runtime=(src/'agent/AgentRuntime.java').read_bytes()
assert hashlib.sha256(runtime).hexdigest()=='a3b7ebf1b13cb08d10cecc8585531c442bfd04405fe53c7c1012e3541ab22f9c','AgentRuntime not frozen'
config=(src/'agent/AgentConfigStore.java').read_bytes()
assert hashlib.sha256(config).hexdigest()=='09cc3a4e5d9f1497d88295f34e5fb9ec316fa0ab708c8de20b1e98362d7d25bb','ConfigStore not frozen'
assert 'scrollBottom' not in (src/'ui/AgentPanel.java').read_text(), 'R11-Hotfix2 no-scroll regression'
java=shutil.which('java');javac=shutil.which('javac')
if java and javac:
    with TemporaryDirectory(prefix='lunaxy_31_') as tmp:
        result=subprocess.run([javac,'-encoding','UTF-8','-d',tmp,str(src/'data/ListeningAnalytics.java'),
             str(root/'tests/MusicIntelligence31AnalyticsRuntimeTest.java')],capture_output=True,text=True,timeout=25)
        assert result.returncode==0, 'analytics javac failed:\n'+result.stderr
        result=subprocess.run([java,'-cp',tmp,'MusicIntelligence31AnalyticsRuntimeTest'],capture_output=True,text=True,timeout=15)
        assert result.returncode==0, 'analytics JVM behavior failed:\n'+result.stdout+result.stderr
        assert 'TOTAL_PASS=14' in result.stdout
        print('PASS 14 production-Java listening-analysis behavior assertions')
else: print('SKIP JVM: JDK missing')
print('PASS Music Intelligence 3.1 DB safety, bridge, AgentRuntime freeze, QA mirror, no-scroll')
