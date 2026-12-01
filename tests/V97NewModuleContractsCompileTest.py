from pathlib import Path
import tempfile,subprocess,sys
root=Path(__file__).resolve().parents[1]
src=root/'app/src/main/java/com/xingyu/music'
with tempfile.TemporaryDirectory(prefix='v97_newclasses_') as temp:
 d=Path(temp)
 def put(rel,code):
  p=d/rel;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(code)
 put('android/content/Context.java','''package android.content; public class Context {public static final int MODE_PRIVATE=0; public Context getApplicationContext(){return this;} public SharedPreferences getSharedPreferences(String k,int m){return null;}}''')
 put('android/content/SharedPreferences.java','''package android.content;public interface SharedPreferences {String getString(String k,String d);long getLong(String k,long d);Editor edit();interface Editor{Editor putString(String k,String v);Editor putLong(String k,long v);Editor remove(String k);void apply();}}''')
 put('android/content/ContentValues.java','''package android.content; public class ContentValues{public void put(String k,String v){}public void put(String k,long v){}}''')
 put('android/database/Cursor.java','''package android.database;public interface Cursor extends java.lang.AutoCloseable {boolean moveToFirst();boolean moveToNext();String getString(int i);long getLong(int i);void close();}''')
 put('android/database/sqlite/SQLiteDatabase.java','''package android.database.sqlite;import android.content.ContentValues;import android.database.Cursor;public class SQLiteDatabase {public void execSQL(String sql){}public long insertOrThrow(String table,String c,ContentValues v){return 0;}public Cursor rawQuery(String sql,String[] args){return null;}public int update(String table,ContentValues v,String where,String[] args){return 0;}public int delete(String table,String where,String[] args){return 0;}public void beginTransaction(){}public void setTransactionSuccessful(){}public void endTransaction(){}}''')
 put('android/database/sqlite/SQLiteOpenHelper.java','''package android.database.sqlite;import android.content.Context;public abstract class SQLiteOpenHelper {public SQLiteOpenHelper(Context c,String n,Object o,int v){}public SQLiteDatabase getReadableDatabase(){return null;}public SQLiteDatabase getWritableDatabase(){return null;}public abstract void onCreate(SQLiteDatabase d);public abstract void onUpgrade(SQLiteDatabase d,int o,int n);}''')
 put('org/json/JSONTokener.java','''package org.json; public class JSONTokener{public JSONTokener(String s){}public Object nextValue(){return new JSONArray();}}''')
 put('org/json/JSONArray.java','''package org.json;public class JSONArray {public JSONArray(){}public JSONArray(String v){}public JSONArray put(Object v){return this;}public int length(){return 0;}public JSONObject optJSONObject(int i){return null;}public Object opt(int i){return null;} public String toString(){return "[]";}}''')
 put('org/json/JSONObject.java','''package org.json;public class JSONObject {public JSONObject(){}public JSONObject(String s){}public JSONObject put(String k,Object v){return this;}public String optString(String k,String d){return d;}public String optString(String k){return "";}public long optLong(String k,long d){return d;}public int optInt(String k,int d){return d;}public double optDouble(String k,double d){return d;}public JSONArray optJSONArray(String k){return null;}public Object opt(String k){return null;} }''')
 put('com/xingyu/music/model/Song.java','''package com.xingyu.music.model;public class Song {public String title,artist,album;public long durationMs;}''')
 put('com/xingyu/music/model/ImportedPlaylist.java','''package com.xingyu.music.model;import java.util.*;public class ImportedPlaylist{public List<Song> songs;}''')
 put('com/xingyu/music/data/Http.java','''package com.xingyu.music.data;import java.util.*;public class Http {public static class Response{public int code;public String body;}public static Response get(String x,Map<String,String> h,int c,int r) throws Exception{return new Response();}public static Response postRaw(String x,Map<String,String> h,String t,int ms)throws Exception{return new Response();}}''')
 put('com/xingyu/music/data/PersonalizationStore.java','''package com.xingyu.music.data;import java.util.*;public class PersonalizationStore{public List<String> knownTrackKeys(){return Collections.emptyList();}}''')
 put('com/xingyu/music/data/RecommendationEngine.java','''package com.xingyu.music.data;import java.util.*;import com.xingyu.music.model.*;public class RecommendationEngine{public List<Song> privateRadio(List<Song> favorites,List<ImportedPlaylist> playlists,List<Song> history,int max,String style){return Collections.emptyList();}}''')
 real=['data/DiscoveryIdentity.java','data/TrackNeighborDiscovery.java','data/FavoriteTrackRadioV97.java','data/RecommendationRefreshV97.java','data/AgentConversationStore.java','data/LightweightAudioFeatures.java']
 sourcefiles=list(d.rglob('*.java'))+[src/x for x in real]
 cmd=['javac','-encoding','UTF-8','-d',str(d/'out'),*map(str,sourcefiles)]
 r=subprocess.run(cmd,capture_output=True,text=True,timeout=35)
 print('Compiled new data modules (using Android contract stubs):',len(real),'returncode',r.returncode)
 print(r.stderr[:8000]);assert r.returncode==0
