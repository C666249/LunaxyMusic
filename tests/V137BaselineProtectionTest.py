"""Protect every untouched V133 Java class by SHA-256, including playback, DB, radio and old wake logic."""
from pathlib import Path
import hashlib,json
p=Path(__file__).resolve().parents[1]
for prefix in ('app','qa/android-project/app'):
    locked=json.loads((p/'tests'/('v137-protected-'+prefix.replace('/','-')+'.json')).read_text())
    root=p/prefix/'src/main/java/com/xingyu/music'
    for name,digest in locked.items():
        actual=hashlib.sha256((root/name).read_bytes()).hexdigest()
        assert actual==digest, name
    assert len(locked)>145
assert not (p/'app/src/main/java/com/xingyu/music/rhythm').exists()
assert not (p/'app/src/main/java/com/xingyu/music/agent/VoiceDiagnosticActivity.java').exists()
assert not (p/'app/src/main/java/com/xingyu/music/agent/WakePhraseMatcher.java').exists()
print('PASS V137: 310+ V133 production/QA Java hashes protected, no rhythm/wake enhancements')
