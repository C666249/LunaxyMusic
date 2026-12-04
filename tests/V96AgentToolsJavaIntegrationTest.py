from pathlib import Path
import tempfile,subprocess,sys,re
root=Path(__file__).resolve().parents[1]
with tempfile.TemporaryDirectory(prefix='v96_javac_') as td:
 d=Path(td)
 def put(path,s):
  p=d/'src'/path;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(s,encoding="utf-8")
 put('android/content/SharedPreferences.java','''package android.content;import java.util.*;public interface SharedPreferences {String getString(String k,String d);Editor edit();interface Editor{Editor putString(String k,String v);void apply();}}''')
 put('android/content/Context.java','''package android.content;import java.util.*;public class Context {public static final int MODE_PRIVATE=0; static final Map<String,String> DATA=new HashMap<>(); public Context getApplicationContext(){return this;}public SharedPreferences getSharedPreferences(String name,int mode){return new SharedPreferences(){public String getString(String k,String v){return DATA.getOrDefault(k,v);} public Editor edit(){return new Editor(){public Editor putString(String k,String v){DATA.put(k,v);return this;}public void apply(){}};}};}}''')
 put('android/text/Html.java','''package android.text;public class Html{public static final int FROM_HTML_MODE_LEGACY=0;public static String fromHtml(String x,int f){return x;}}''')
 put('org/json/JSONArray.java','''package org.json;import java.util.*;public class JSONArray{public final List<Object> a=new ArrayList<>();public JSONArray(){}public JSONArray put(Object v){a.add(v);return this;}public int length(){return a.size();} public String optString(int i,String v){return i>=0&&i<a.size()?String.valueOf(a.get(i)):v;}public JSONObject optJSONObject(int i){return i>=0&&i<a.size()&&a.get(i) instanceof JSONObject?(JSONObject)a.get(i):null;}public Object opt(int i){return i>=0&&i<a.size()?a.get(i):null;}public String toString(){return a.toString();}}''')
 put('org/json/JSONObject.java','''package org.json;import java.util.*;public class JSONObject{public final Map<String,Object> m=new LinkedHashMap<>();public static final Object NULL=new Object();public JSONObject(){}public JSONObject(Map<String,Object> values){m.putAll(values);}public Object opt(String key){return m.get(key);}public boolean isNull(String key){return m.get(key)==null||m.get(key)==NULL;}public Iterator<String> keys(){return m.keySet().iterator();}public JSONObject put(String k,Object v){m.put(k,v);return this;}public String optString(String k,String def){return m.containsKey(k)?String.valueOf(m.get(k)):def;}public String optString(String k){return optString(k,"");}public int optInt(String k){return optInt(k,0);}public int optInt(String k,int def){Object o=m.get(k);return o instanceof Number?((Number)o).intValue():def;}public boolean optBoolean(String k,boolean def){Object o=m.get(k);return o instanceof Boolean?(Boolean)o:def;}public JSONArray optJSONArray(String k){return m.get(k) instanceof JSONArray?(JSONArray)m.get(k):null;}public JSONObject optJSONObject(String k){return m.get(k) instanceof JSONObject?(JSONObject)m.get(k):null;}public boolean has(String k){return m.containsKey(k);}public String toString(){return m.toString();}}''')
 put('com/xingyu/music/playback/PlaybackService.java','package com.xingyu.music.playback; public class PlaybackService { public static int storedImmersiveTimeoutSeconds(android.content.Context context){ return 10; } }')
 put('com/xingyu/music/data/Http.java','''package com.xingyu.music.data;import java.util.Map;public class Http{public static class Response{public int code;public String body;}public static Response get(String s,Map<String,String> h,int a,int b){return new Response();}}''')
 put('com/xingyu/music/model/Song.java','''package com.xingyu.music.model;public final class Song{public final String title,artist,album;public long durationMs;public Song(String t,String a){title=t;artist=a;album="";}public String sourceLabel(){return "QQ";}public String key(){return title+"|"+artist;}}''')
 put('com/xingyu/music/model/ImportedPlaylist.java','''package com.xingyu.music.model;import java.util.*;public final class ImportedPlaylist{public String id,name,source;public List<Song> songs;public ImportedPlaylist(String n,List<Song> s){id=n;name=n;source="local";songs=s;}}''')
 put('com/xingyu/music/data/RecommendationEngine.java','''package com.xingyu.music.data;import java.util.*;public class RecommendationEngine{public static class ArtistInsight{public String name;public double overall,long180,medium30,short7,session;}public static class PersonalizationInsights{public List<ArtistInsight> artists=new ArrayList<>();public List<String> styleHints=new ArrayList<>();public int maturity,learnedTracks,recentEvents,completes,skips,replays,favoritesAdded;}}''')
 # fake env with explicit methods, javac catches changed API on real interface
 put('TestV96.java','''import com.xingyu.music.agent.*;import com.xingyu.music.model.*;import com.xingyu.music.data.*;import android.content.*;import org.json.*;import java.util.*;
public class TestV96 {
 static Song seed=new Song("我不配","周杰伦"),rec1=new Song("新歌A","方大同"),rec2=new Song("新歌B","陶喆");
 static class Env implements AgentEnvironment {
  List<Song> queue=new ArrayList<>(Arrays.asList(seed));
  int lyricCalls=0,similarCalls=0;
  List<ImportedPlaylist> saved = new ArrayList<>(Arrays.asList(new ImportedPlaylist("网易+QQ",new ArrayList<>())));
  public List<Song> agentRecent(){return Arrays.asList(seed);}public List<Song> agentFavorites(){return Arrays.asList(seed);}public List<ImportedPlaylist> agentPlaylists(){return Arrays.asList(new ImportedPlaylist("收藏",Arrays.asList(seed,seed,rec1)),saved.get(0));}
  public RecommendationEngine.PersonalizationInsights agentInsights(){return new RecommendationEngine.PersonalizationInsights();}
  public List<Song> agentRecommendations(String m,int l){return Arrays.asList(rec1,rec2);}
  public List<Song> agentRecommendations(String m,int l,String s){return Arrays.asList(rec1,rec2);}
  public List<Song> agentSearchCatalog(String q,int l){if(q.contains("冻结"))return Arrays.asList(new Song("冻结 Live","林俊杰"),new Song("冻结","林俊杰"));if(q.contains("如果呢"))return Arrays.asList(new Song("如果呢","翻唱歌手"),new Song("如果呢","郑润泽"));return Arrays.asList(seed);}
  public List<Song> agentSearchByLyric(String q,int l){lyricCalls++;return Arrays.asList(seed);}
  public List<Song> agentFindSimilarSongs(Song s,String style,int n){similarCalls++;return Arrays.asList(rec1,rec2);}
  public List<ImportedPlaylist> agentCreatePlaylist(String n){return agentPlaylists();}public List<ImportedPlaylist> agentRenamePlaylist(String id,String n){return agentPlaylists();}public List<ImportedPlaylist> agentDeletePlaylist(String id){return agentPlaylists();}
  public List<ImportedPlaylist> agentAddSongsToPlaylist(String p,List<Song> l){ImportedPlaylist found=saved.get(0);for(Song song:l){boolean exists=false;for(Song t:found.songs)if(t.key().equals(song.key()))exists=true;if(!exists)found.songs.add(song);}return agentPlaylists();}public List<ImportedPlaylist> agentRemoveSongsFromPlaylist(String p,List<String> l){return agentPlaylists();}public List<ImportedPlaylist> agentSetPlaylistOrder(String p,List<Song> l){return agentPlaylists();}
  public JSONObject agentPlaybackState(){return new JSONObject().put("queue_index",0);}public List<Song> agentQueueSnapshot(){return new ArrayList<>(queue);}
  public void agentPlaySong(Song s){}public void agentPlayQueue(List<Song> l,int i){queue=new ArrayList<>(l);}public void agentQueueAdd(List<Song> songs,String position){queue.addAll(songs);}public void agentQueueRemove(int i){queue.remove(i);}public void agentQueueMove(int a,int b){}public void agentQueuePlayAt(int i){}public void agentPlaybackAction(String a){}public void agentOpenExternalBrowser(String a){}
 }
 static void check(boolean b,String s){if(!b)throw new AssertionError(s);}
 public static void main(String[]x) throws Exception{
  Env e=new Env();AgentToolRegistry tools=new AgentToolRegistry(new Context(),e);
  String l=tools.execute("search_by_lyric",new JSONObject().put("snippet","你说你有点难追"));check(l.contains("我不配")&&e.lyricCalls==1,"lyric not executed");
  String similar=tools.execute("find_similar_songs",new JSONObject().put("query","我不配"));check(similar.contains("新歌A")&&e.similarCalls==1,"similar not executed");
  check(tools.execute("build_smart_queue",new JSONObject().put("apply","true")).contains("success=false") && e.queue.size()==1,"string boolean bypassed validation");
  check(tools.execute("create_playlist",new JSONObject()).contains("success=false"),"missing required parameter accepted");
  check(tools.execute("add_songs_to_playlist",new JSONObject().put("playlist","网易+QQ").put("song_queries",new JSONArray().put(9))).contains("success=false"),"non-string song accepted");
  String preview=tools.execute("build_smart_queue",new JSONObject().put("limit",2));check(preview.contains("applied=false")&&e.queue.size()==1,"preview mutated queue");
  String commit=tools.execute("build_smart_queue",new JSONObject().put("limit",2).put("apply",true));check(commit.contains("applied=true")&&e.queue.size()==3,"queue commit");
  String recent=tools.execute("get_recent_actions",new JSONObject());check(recent.contains("undo_available=true"),"missing journal");
  String undo=tools.execute("undo_last_music_action",new JSONObject());check(undo.contains("removed_count=2")&&e.queue.size()==1,"undo not safe");
  String audit=tools.execute("audit_playlist",new JSONObject().put("playlist","收藏"));check(audit.contains("duplicate_count=1"),"playlist audit");
  String save=tools.execute("update_taste_preference",new JSONObject().put("field","style").put("value","R&B"));check(save.contains("saved=true"),"taste save");
  String get=new AgentToolRegistry(new Context(),e).execute("get_taste_memory",new JSONObject());check(get.contains("R&B"),"taste persistence");
  String defs=tools.openAiDefinitions().toString();check(defs.contains("find_similar_songs")&&defs.contains("search_by_lyric")&&defs.contains("build_smart_queue"),"schemas absent");
  JSONArray titles=new JSONArray().put("林俊杰 - 冻结").put("郑润泽《如果呢》");
  String inserted=tools.execute("add_songs_to_playlist",new JSONObject().put("playlist","网易+QQ").put("song_queries",titles));
  check(inserted.contains("verified=true")&&inserted.contains("added_count=2")&&e.saved.get(0).songs.size()==2,"single-round add failed: "+inserted);
  String dupe=tools.execute("add_songs_to_playlist",new JSONObject().put("playlist","网易+QQ").put("song_queries",titles));
  check(dupe.contains("added_count=0")&&e.saved.get(0).songs.size()==2,"duplicate mutated playlist");
  String invalid=tools.execute("add_songs_to_playlist",new JSONObject().put("playlist","网易+QQ").put("song_queries",new JSONArray().put("林俊杰 - 冻结").put("不知名 - 不存在")));
  check(invalid.contains("success=false")&&e.saved.get(0).songs.size()==2,"partial write was permitted");
  check(AgentTrackMatcher.matches("郑润泽 - 如果呢","如果呢","郑润泽"),"exact match rejected");
  check(!AgentTrackMatcher.matches("林俊杰 - 冻结","冻结 Live","林俊杰"),"live substituted");
  check(!AgentTrackMatcher.matches("林俊杰 - 冻结","冻结","其他歌手"),"wrong artist accepted");
  System.out.println("V99 registry javac+runtime: existing 10 + six one-shot playlist/matcher checks PASS");
 }
}''')
 files=list((d/'src').rglob('*.java'))+[root/'app/src/main/java/com/xingyu/music/agent/AgentEnvironment.java',root/'app/src/main/java/com/xingyu/music/agent/AgentToolRegistry.java',root/'app/src/main/java/com/xingyu/music/agent/AgentTrackMatcher.java',root/'app/src/main/java/com/xingyu/music/agent/AgentQueuePlacement.java',root/'app/src/main/java/com/xingyu/music/agent/AgentQueueInsertion.java']
 command=['javac','-J-Duser.language=en','-encoding','UTF-8','-d',str(d/'classes'),*map(str,files)]
 x=subprocess.run(command,stdout=subprocess.PIPE,stderr=subprocess.PIPE,text=True,encoding="utf-8",timeout=35)
 if x.returncode:
  print('JAVAC FAILURE\n'+x.stderr[:8000]);sys.exit(1)
 x=subprocess.run(['java','-cp',str(d/'classes'),'TestV96'],stdout=subprocess.PIPE,stderr=subprocess.PIPE,text=True,encoding="utf-8",timeout=15)
 print(x.stdout+x.stderr)
 if x.returncode:sys.exit(1)
