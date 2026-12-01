#!/usr/bin/env python3
"""Executable Music Intelligence 3.0 guarantees, no network, no Android runtime.

Compiles real production DiscoveryIdentity/MusicStyleEvidence against tiny public-model
stubs, then tests runtime behavior with catalog source/duration/format drift.
"""
from pathlib import Path
from tempfile import TemporaryDirectory
import subprocess, shutil

root=Path(__file__).resolve().parents[1]
source=root/'app/src/main/java/com/xingyu/music/data'
engine=(source/'RecommendationEngine.java').read_text(encoding='utf-8')
main=(root/'app/src/main/java/com/xingyu/music/MainActivity.java').read_text(encoding='utf-8')
registry=(root/'app/src/main/java/com/xingyu/music/agent/AgentToolRegistry.java').read_text(encoding='utf-8')
assert 'music-intelligence-3.0-discovery-only' in engine
assert 'known.contains(identity) || previouslySuggested.contains(identity)' in engine
assert 'DiscoveryIdentity.isBadDiscoveryVersion(candidate.song)' in engine
assert 'Never fill a sparse discovery feed with favorites' in engine
assert 'return new ArrayList<>()' in engine[engine.index('public List<Song> dailyLocalPreview'):engine.index('public List<Song> daily(')]
assert 'rememberExposure(' in engine
assert 'SearchRanker.mergeAndRank(query, results,' in engine
assert 'if (kugou != null)' in engine and 'if (kuwo != null)' in engine
assert 'new RecommendationEngine(this, netease, qq, kuwo, kugou,' in main
assert 'R5 AgentRuntime / AgentToolRegistry loop stays byte-identical' in main
assert '"get_personalized_recommendations"' in registry and '"style_requested"' in registry
# R11-Hotfix2 no jump regression must stay in force (R12 not included).
assert 'scrollBottom()' not in (root/'app/src/main/java/com/xingyu/music/ui/AgentPanel.java').read_text(encoding='utf-8')

javac=shutil.which('javac')
java=shutil.which('java')
if not javac or not java:
    print('SKIP JVM runtime tests: JDK unavailable; structural checks PASS')
    raise SystemExit(0)

stubs={
 'com/xingyu/music/model/Song.java': """package com.xingyu.music.model;
public final class Song {
 public final String source, sourceId,title,artist,album;
 public final long durationMs;
 public Song(String provider,String id,String t,String a,String album,long duration) {
   this.source=provider;this.sourceId=id;this.title=t;this.artist=a;this.album=album;this.durationMs=duration;
 }
}""",
 'com/xingyu/music/model/ImportedPlaylist.java': """package com.xingyu.music.model;
import java.util.*;
public final class ImportedPlaylist {
 public final String name;public final List<Song> songs;
 public ImportedPlaylist(String name,List<Song> songs){this.name=name;this.songs=songs;}
}""",
 'MusicIntelligenceRuntimeCheck.java': r"""import java.util.*;
import com.xingyu.music.model.*;
import com.xingyu.music.data.*;
public class MusicIntelligenceRuntimeCheck {
  private static int cases=0;
  static void check(boolean x,String why){cases++;if(!x)throw new AssertionError(why);}
  static Song track(String p,String id,String title,String artist,long ms){return new Song(p,id,title,artist,"",ms);}
  public static void main(String[] args) {
    Song jay = track("wy","wy123","我不配","周杰伦",211000);
    Song qqJay = track("tx","tx4","我不配","周杰伦",216000);
    Song live = track("kw","kw100","我不配 (Live)","周杰伦",213000);
    Song cover=track("kg","kg400","我不配","邓嘉澍",211000);
    check(DiscoveryIdentity.key(jay).equals(DiscoveryIdentity.key(qqJay)),"cross-provider identity");
    check(DiscoveryIdentity.key(jay).equals(DiscoveryIdentity.key(live)),"live recording identity");
    check(!DiscoveryIdentity.key(jay).equals(DiscoveryIdentity.key(cover)),"cover artist distinction");
    check(DiscoveryIdentity.isBadDiscoveryVersion(live),"live version excluded");
    check(DiscoveryIdentity.isBadDiscoveryVersion(track("wy","d","我不配 piano Cover","周杰伦",213000)),"cover excluded");
    check(DiscoveryIdentity.isBadDiscoveryVersion(track("wy","d","片段歌","周杰伦",21000)),"short preview excluded");
    check(!DiscoveryIdentity.isBadDiscoveryVersion(jay),"studio version allowed");
    check("r&b".equals(MusicStyleEvidence.normalizeTag("我喜欢 R&B 音乐")),"genre normalization");
    check("neo soul".equals(MusicStyleEvidence.normalizeTag("Neo-Soul")),"neo soul normalization");
    check("".equals(MusicStyleEvidence.normalizeTag("深夜轻柔的节奏")),"no invented genre");
    List<ImportedPlaylist> playlists=Arrays.asList(new ImportedPlaylist("深夜R&B", Arrays.asList(jay, cover, qqJay)));
    Set<String> known=DiscoveryIdentity.known(Arrays.asList(jay),playlists,new ArrayList<Song>(),null);
    check(known.contains(DiscoveryIdentity.key(qqJay)),"cross-provider favorites exclusion");
    check(known.contains(DiscoveryIdentity.key(cover)),"playlist exclusion");
    check(!known.contains(DiscoveryIdentity.key(track("wy","x","新发现","别的歌手",218000))),"new music remains eligible");
    List<String> tags=MusicStyleEvidence.discover(playlists, Arrays.asList(jay),3);
    check(!tags.isEmpty() && "r&b".equals(tags.get(0)),"playlist style evidence");
    Song played=track("wy","wy42","以前听过的歌","歌手X",200000);
    String legacy="以前听过的歌|歌手X|100";
    known=DiscoveryIdentity.known(null,null,null,Arrays.asList(legacy));
    check(known.contains(DiscoveryIdentity.key(played)),"persisted playback ledger excludes heard tracks");
    check(DiscoveryIdentity.key("我不配","周杰伦; 张惠妹").equals(DiscoveryIdentity.key(jay)),"primary artist identity");
    System.out.println("PASS "+cases+" executable Java novelty/genre/identity assertions");
  }
}"""
}
with TemporaryDirectory(prefix='lunaxy3reg_') as temp:
    work=Path(temp)
    for name,code in stubs.items():
        p=work/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(code,encoding='utf-8')
    for name in ['DiscoveryIdentity.java','MusicStyleEvidence.java']:
        p=work/'com/xingyu/music/data'/name;p.parent.mkdir(parents=True,exist_ok=True)
        shutil.copy2(source/name,p)
    comp=subprocess.run([javac,'-encoding','UTF-8','-d',str(work/'classes'),
                         *map(str,work.rglob('*.java'))],text=True,capture_output=True,timeout=20)
    if comp.returncode: raise AssertionError('JVM compilation error:\n'+comp.stderr)
    res=subprocess.run([java,'-cp',str(work/'classes'),'MusicIntelligenceRuntimeCheck'],
                       text=True,capture_output=True,timeout=10)
    if res.returncode:raise AssertionError('runtime assertion error:\n'+res.stderr)
    print(res.stdout.strip())
print('PASS Music Intelligence 3.0 structural and no-auto-scroll/Agent bridge checks')
