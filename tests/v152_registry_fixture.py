"""Compile production registry + real Song/playlist codecs; no live Android or music network."""
from pathlib import Path
import hashlib, os, subprocess, tempfile, urllib.request

ROOT = Path(__file__).resolve().parents[1]
MUSIC = ROOT / 'app/src/main/java/com/xingyu/music'
AGENT = MUSIC / 'agent'
JSON_SHA256 = '3ea61b2a06e31edf1c91134fe9106b0ebb16628be169f3db75bc7a2b06b45796'


def put(d, path, body):
    f = Path(d) / 'src' / path
    f.parent.mkdir(parents=True, exist_ok=True)
    f.write_text(body, encoding='utf-8')
    return f


def fixture(d):
    d = Path(d)
    jar = Path(tempfile.gettempdir()) / 'lunaxy-v152-orgjson-20250517.jar'
    if not jar.is_file():
        # Public Actions runners can be throttled by one Maven Central front door.
        # All mirrors must provide the exact same pinned test-only artifact.
        path = '/maven2/org/json/json/20250517/json-20250517.jar'
        hosts = ('https://repo.maven.apache.org',
                 'https://maven-central.storage-download.googleapis.com',
                 'https://repo1.maven.org')
        errors = []
        for host in hosts:
            try:
                with urllib.request.urlopen(host + path, timeout=12) as response:
                    data = response.read(256 * 1024 + 1)
            except OSError as error:
                errors.append(str(error))
                continue
            if hashlib.sha256(data).hexdigest() != JSON_SHA256:
                raise ValueError('Untrusted org.json test library')
            jar.write_bytes(data)
            break
        else:
            raise OSError('Unable to fetch the pinned org.json test library: ' + '; '.join(errors))
    if hashlib.sha256(jar.read_bytes()).hexdigest() != JSON_SHA256:
        raise ValueError('Unexpected org.json test library')
    put(d,'android/content/SharedPreferences.java','''package android.content;
public interface SharedPreferences {
    String getString(String k,String def);
    Editor edit();
    interface Editor { Editor putString(String k,String v); Editor remove(String k); boolean commit(); void apply(); }
}''')
    put(d,'android/content/Context.java','''package android.content;
import java.util.*;
public class Context {
    public static final int MODE_PRIVATE=0;
    private final Map<String,String> data=new java.util.concurrent.ConcurrentHashMap<>();
    public Context getApplicationContext(){return this;}
    public SharedPreferences getSharedPreferences(String file,int mode){
        final String prefix=file+":";
        return new SharedPreferences(){
            public String getString(String key,String def){return data.getOrDefault(prefix+key,def);}
            public Editor edit(){ return new Editor(){
                public Editor putString(String k,String v){data.put(prefix+k,v);return this;}
                public Editor remove(String k){data.remove(prefix+k);return this;}
                public boolean commit(){return true;}
                public void apply(){}
            };}
        };
    }
}''')
    put(d,'android/text/Html.java','''package android.text; public class Html{public static final int FROM_HTML_MODE_LEGACY=0;public static String fromHtml(String x,int f){return x;}}''')
    put(d,'android/util/Log.java','''package android.util; public class Log{public static int w(String tag,String label,Throwable e){return 0;}}''')
    put(d,'android/os/SystemClock.java','''package android.os; public class SystemClock {public static long elapsedRealtime(){return System.nanoTime()/1000000L;}}''')
    put(d,'com/xingyu/music/playback/PlaybackService.java','''package com.xingyu.music.playback; public class PlaybackService {public static int storedImmersiveTimeoutSeconds(android.content.Context context){return 10;}}''')
    put(d,'com/xingyu/music/data/Http.java','''package com.xingyu.music.data; import java.util.Map; public class Http{public static class Response{public int code;public String body;}public static Response get(String s,Map<String,String> h,int a,int b){throw new AssertionError("No network calls allowed");}}''')
    put(d,'com/xingyu/music/data/RecommendationEngine.java','''package com.xingyu.music.data; import java.util.*; public class RecommendationEngine{public static class ArtistInsight{public String name;public double overall,long180,medium30,short7,session;}public static class PersonalizationInsights{public List<ArtistInsight> artists=new ArrayList<>();public List<String> styleHints=new ArrayList<>();public int maturity,learnedTracks,recentEvents,completes,skips,replays,favoritesAdded;}}''')
    sources=[MUSIC/'model'/(n+'.java') for n in ('ImportedPlaylist','Song','SourceVariant')]
    sources += [MUSIC/'data/MusicStyleEvidence.java']
    sources += [AGENT/(n+'.java') for n in ('AgentEnvironment','AgentTasteFeedback','AgentToolRegistry','AgentTrackMatcher','AgentEvidence','AgentQueueInsertion','AgentQueuePlacement','AgentLocalState','AgentUndoJournal','AgentMusicMemory') if (AGENT/(n+'.java')).is_file()]
    return sources, jar


def run(d, sources, jar, main):
    classes = Path(d) / 'classes'
    files = sorted((Path(d)/'src').rglob('*.java')) + list(sources)
    if AGENT/'AgentTask.java' in files:
        files.append(AGENT/'AgentResultPlaylist.java')
        files.extend([AGENT/'AgentSemanticPlan.java', AGENT/'AgentPlaylistPlanner.java', AGENT/'AgentRecommendation.java', MUSIC/'data/DiscoveryIdentity.java'])
    subprocess.run(['javac','-encoding','UTF-8','-cp',str(jar),'-d',str(classes), *map(str,files)], check=True, timeout=60)
    subprocess.run(['java','-ea','-cp',os.pathsep.join([str(classes),str(jar)]),main],check=True,timeout=40)
