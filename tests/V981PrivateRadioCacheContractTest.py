"""Compile durable snapshot against Android/Song contracts and verify explicit-refresh wiring."""
from pathlib import Path
import subprocess, tempfile
root = Path(__file__).resolve().parents[1]
src = root/'app/src/main/java/com/xingyu/music'
main = (src/'MainActivity.java').read_text(encoding='utf-8')
start = main.index('    private void openPrivateRadio(boolean newBatchRequested) {')
end = main.index('    private String recommendationSubtitle', start)
radio=main[start:end]
assert 'PrivateRadioSnapshotV981.read(this, 30)' in radio
assert 'PrivateRadioSnapshotV981.write(this,' in radio
assert 'privateRadioDeckSongs' in radio
assert 'requestPrivateRadioDeckMore()' in radio
assert 'PrivateRadioFeedV110.nextBatch' in radio
assert '"private".equals(openSmartCollection.kind)' in main
assert 'openDailyRecommendations(true)' in main
assert any(f'versionName = "{v}-' in (root/'app/build.gradle.kts').read_text()
           for v in ("101", "103", "104", "105", "106", "107", "108", "109", "110", "111", "112", "113", "114", "115", "116", "117", "118", "119"))

stubs={
'android/content/Context.java': 'package android.content;public class Context{public static final int MODE_PRIVATE=0;public Context getApplicationContext(){return this;}public SharedPreferences getSharedPreferences(String key,int mode){return null;}}',
'android/content/SharedPreferences.java': 'package android.content;public interface SharedPreferences{String getString(String key,String def);Editor edit();interface Editor{Editor putString(String key,String value);Editor putLong(String key,long value);void apply();}}',
'com/xingyu/music/model/Song.java': 'package com.xingyu.music.model;import org.json.JSONObject;public class Song{public String title="x", sourceId="1";public String key(){return "x";}public JSONObject toJson(){return new JSONObject();}public static Song fromJson(JSONObject o){return new Song();}}',
'org/json/JSONArray.java': 'package org.json;public class JSONArray{public JSONArray(){}public JSONArray(String s){}public int length(){return 0;}public JSONObject optJSONObject(int i){return null;}public JSONArray put(Object v){return this;}public String toString(){return "[]";}}',
'org/json/JSONObject.java': 'package org.json;public class JSONObject{}',
}
with tempfile.TemporaryDirectory(prefix='v981-radio-cache-') as temp:
    root_tmp=Path(temp)
    for rel, content in stubs.items():
        p=root_tmp/rel
        p.parent.mkdir(parents=True,exist_ok=True)
        p.write_text(content,encoding='utf-8')
    cmd=['javac','-encoding','UTF-8','-d',str(root_tmp/'out'),
          *map(str,root_tmp.rglob('*.java')),
          str(src/'data/PrivateRadioSnapshotV981.java')]
    x=subprocess.run(cmd,capture_output=True,text=True,timeout=25)
    assert x.returncode==0,x.stderr
print('PASS V110 radio deck durable snapshot, background refill, daily independence and Java snapshot contract')
