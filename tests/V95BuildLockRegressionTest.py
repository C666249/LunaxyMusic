"""V95 immutable playback baseline + read-only Taste Analytics integration."""
import hashlib,json,re
from pathlib import Path
root=Path(__file__).resolve().parents[1]
source=root/'app/src/main/java/com/xingyu/music'
qa=root/'qa/android-project/app/src/main/java/com/xingyu/music'
lock=json.loads((root/'tests/playback-chain-lock.json').read_text())
for key,digest in lock.items():
    p,_,method=key.partition('#')
    data=(root/p).read_bytes()
    if method:
        s=data.decode().replace('\r\n','\n')
        m=re.search(r'(?:private|public|protected)\s+(?:static\s+)?[\w<>]+\s+'+re.escape(method)+r'\(',s)
        assert m is not None,key
        i=s.index('{',m.start());j=i+1;depth=1
        while depth and j<len(s):
            depth+=(s[j]=='{')-(s[j]=='}');j+=1
        data=s[i:j].encode()
    assert hashlib.sha256(data).hexdigest()==digest,'SHA lock violation '+key
assert hashlib.sha256((source/'data/PersonalizationStore.java').read_bytes()).hexdigest()==lock['app/src/main/java/com/xingyu/music/data/PersonalizationStore.java']
for p in ('data/PersonalizationStore.java','data/ListeningAnalyticsReader.java'):
    assert (source/p).read_bytes()==(qa/p).read_bytes(), 'QA mirror: '+p
# V115 already diverged from the older QA mirror in MainActivity; freeze its actual approved byte baseline instead.
from v119_mainactivity_guard import verify_main_activity_v119
assert verify_main_activity_v119(source/'MainActivity.java')
reader=(source/'data/ListeningAnalyticsReader.java').read_text()
assert 'SQLiteDatabase.OPEN_READONLY' in reader and 'getWritableDatabase' not in reader
assert 'xingyu_personalization_v2.db' in reader and 'ListeningAnalytics.analyze(' in reader
assert 'ListeningAnalyticsReader.read(' in (source/'MainActivity.java').read_text()
assert 'listeningAnalytics(int days' not in (source/'data/PersonalizationStore.java').read_text()
assert 'dependsOn(verifyPlaybackChainLock)' in (root/'app/build.gradle.kts').read_text()
gradle=(root/'app/build.gradle.kts').read_text()
assert (('versionName = "119-beta"' in gradle and 'versionCode = 1191' in gradle and 'applicationId = "com.xingyu.music.beta1"' in gradle) or ('versionName = "119-stable"' in gradle and 'versionCode = 1192' in gradle and 'applicationId = "com.xingyu.music"' in gradle) or (('versionName = "117-beta"' in gradle and 'versionCode = 1171' in gradle and 'applicationId = "com.xingyu.music.beta1"' in gradle) or ('versionName = "117-stable"' in gradle and 'versionCode = 1172' in gradle and 'applicationId = "com.xingyu.music"' in gradle) or ('versionName = "116-beta"' in gradle and 'versionCode = 1161' in gradle and 'applicationId = "com.xingyu.music.beta1"' in gradle) or ('versionName = "116-stable"' in gradle and 'versionCode = 1162' in gradle and 'applicationId = "com.xingyu.music"' in gradle)))
print(f'PASS V95: {len(lock)} Gradle-aligned playback chain locks, read-only analytics, QA mirror, version identity')
