from pathlib import Path
import tempfile,subprocess
root=Path(__file__).resolve().parent
# input path as cli
import sys
project=Path(sys.argv[1]) if len(sys.argv)>1 else Path(__file__).resolve().parents[1]; src=project/'app/src/main/java/com/xingyu/music'
feed=src/'data/PrivateRadioFeedV110.java'
ui=src/'ui/PrivateRadioDeckView.java'
activity=(src/'MainActivity.java').read_text()
view=ui.read_text()
assert '"private".equals(openSmartCollection.kind)' in activity
assert 'return privateRadioDeckPage()' in activity
assert 'privateRadioDeckSongs.size() - index <= 5' in activity
assert 'PrivateRadioSnapshotV981.write' in activity
assert 'requestPrivateRadioDeckMore();' in activity
assert 'stage.setOnTouchListener' in view
assert 'buildCard(tracks.get(n),n)' in view and 'cards.get(index)' in view
assert 'SpringMotion.isReducedMotion()' in view
# V118 uses velocity-scaled, fully exiting 2D flights instead of V110's fixed 325dp slide.
assert 'VelocityTracker.obtain()' in view
assert 'Math.max(stage.getHeight() * .92f, outgoing.getHeight() + dp(105))' in view
assert '.scaleX(.90f).scaleY(.90f).alpha(0f)' in view
assert 'content.setClipChildren(false)' in view and 'playerFace.setClipChildren(false)' in view
assert 'LOOKAHEAD = 4' in view
# Check the old daily recommendation flow untouched.
assert 'openDailyRecommendations(true)' in activity
stubs={
'com/xingyu/music/model/Song.java': '''package com.xingyu.music.model;public class Song {public String sourceId,title,artist,album; public long durationMs; public Song(String title,String artist){this.title=title;this.artist=artist;sourceId=title;album="";durationMs=200000;} }''',
'com/xingyu/music/model/ImportedPlaylist.java': '''package com.xingyu.music.model;import java.util.*;public class ImportedPlaylist{public List<Song> songs=new ArrayList<>();}''',
'com/xingyu/music/data/MusicStyleEvidence.java': '''package com.xingyu.music.data;import com.xingyu.music.model.*;import java.util.*;public class MusicStyleEvidence{public static List<String> discover(List<ImportedPlaylist> p,List<Song> s,int n){return Collections.emptyList();}}''',
'com/xingyu/music/data/DiscoveryIdentity.java': '''package com.xingyu.music.data;import com.xingyu.music.model.*;import java.util.*;public class DiscoveryIdentity {public static String normalize(String s){return s.trim().toLowerCase();}public static String key(Song s){return s.title.toLowerCase()+"|"+s.artist.toLowerCase();}public static void add(Set<String> v,List<Song> s){for(Song x:s)v.add(key(x));}public static boolean isBadDiscoveryVersion(Song s){return s.title.contains("Live");}}'''
}
runner='''import java.util.*;import com.xingyu.music.model.*;import com.xingyu.music.data.*;
class VerifyFeed {
 static void check(boolean x,String label){if(!x)throw new AssertionError(label);}
 public static void main(String[] a){
  Song seed=new Song("favorite","Artist");Song heard=new Song("heard","Artist");
  Song fresh=new Song("new song","Artist");Song next=new Song("another","Artist");Song bad=new Song("Live version","Artist");
  ArrayList<Song> f=new ArrayList<>(Arrays.asList(seed));ArrayList<Song> history=new ArrayList<>(Arrays.asList(heard));
  Set<String> seen=new HashSet<>();
  PrivateRadioFeedV110.Catalog catalog=(q,n,p)->Arrays.asList(seed,heard,fresh,next,bad);
  List<Song> out=PrivateRadioFeedV110.nextBatch(catalog,f,Collections.emptyList(),history,seen,0,12);
  check(out.size()==2,"exclude favorites and heard, cap same artist to two");
  check(out.get(0)==fresh && out.get(1)==next,"recommend only unfamiliar eligible tracks");
  for(Song s:out)seen.add(DiscoveryIdentity.key(s));
  check(PrivateRadioFeedV110.nextBatch(catalog,f,Collections.emptyList(),history,seen,1,12).isEmpty(),"no session repeats");
  check(PrivateRadioFeedV110.nextBatch(catalog,new ArrayList<>(),Collections.emptyList(),new ArrayList<>(),seen,2,8).isEmpty(),"no seed no invented song");
  check(PrivateRadioFeedV110.nextBatch((q,n,p)->{throw new Exception("network");},f,Collections.emptyList(),history,seen,2,8).isEmpty(),"network fail graceful");
  System.out.println("PASS V110 catalogue refill, freshness, dedupe, exhaustion, network fallback");
 }
}
'''
with tempfile.TemporaryDirectory(prefix='v110-contract-') as temp:
 tmp=Path(temp);paths=[]
 for k,v in stubs.items():
  p=tmp/k;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(v);paths.append(str(p))
 r=tmp/'VerifyFeed.java';r.write_text(runner)
 cp=subprocess.run(['javac','-encoding','UTF-8','-d',str(tmp/'out'),str(feed),str(r),*paths],capture_output=True,text=True,timeout=30)
 assert cp.returncode==0,cp.stderr
 cp=subprocess.run(['java','-cp',str(tmp/'out'),'VerifyFeed'],capture_output=True,text=True,timeout=15)
 assert cp.returncode==0,cp.stderr
 print(cp.stdout.strip())
print('PASS V110 deck gesture/slot/prefetch/navigation and Daily recommendation isolation contracts')
