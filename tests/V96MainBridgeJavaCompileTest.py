"""Compile and run V96 MainActivity lyric/similarity methods with typed minimal host stubs."""
from pathlib import Path
import sys, tempfile, subprocess
root=Path(sys.argv[1]) if len(sys.argv)>1 else Path(__file__).resolve().parents[1]
src=(root/'app/src/main/java/com/xingyu/music/MainActivity.java').read_text()
start=src.index('    private static String agentDiscoveryIdentity(Song s)')
end=src.index('    @Override public List<Song> agentSearchCatalog(',start)
bridge=src[start:end]
main='''import java.util.*;
import java.util.concurrent.*;
interface BridgeIface {
    List<Song> agentSearchByLyric(String s,int n) throws Exception;
    List<Song> agentFindSimilarSongs(Song s,String style,int n) throws Exception;
}
class Song {
    final String title,artist,source;Song(String t,String a,String s){title=t;artist=a;source=s;}
    String key(){return title+"|"+artist+"|"+source;}
}
class ImportedPlaylist { }
class FavoriteTrackRadioV97 {
    List<Song> confirmedSimilarTo(Song seed,List<Song> favorites,List<ImportedPlaylist> playlists,List<Song> history,int limit) {
        // Independent callback signature mirrors production. Empty recording index -> preserve V96 fallback.
        return Collections.emptyList();
    }
}
class NeteaseLyricSearchApi {
    static class Hit{Song song;Hit(Song s){song=s;}}
    List<Hit> search(String s,int n){return Arrays.asList(new Hit(new Song("同一歌曲","周杰伦","wy")),new Hit(new Song("另一首","方大同","wy")));}
}
class QQMusicLyricSearchApi {
    static class Hit{Song song;Hit(Song s){song=s;}}
    List<Hit> search(String s,int n){return Arrays.asList(new Hit(new Song("同一歌曲","周杰伦","qq")),new Hit(new Song("第三首","陶喆","qq")));}
}
public class TestMainBridge implements BridgeIface {
    Object recommendations = new Object();
    Object personalizationStore = new Object();
    final FavoriteTrackRadioV97 newRadio = new FavoriteTrackRadioV97();
    FavoriteTrackRadioV97 favoriteRadioV97(){return newRadio;}
    List<Song> agentFavorites(){return Collections.emptyList();}
    List<ImportedPlaylist> agentPlaylists(){return Collections.emptyList();}
    List<Song> agentRecent(){return Collections.emptyList();}
    final ExecutorService io=Executors.newFixedThreadPool(6);
    final NeteaseLyricSearchApi neteaseLyricSearch=new NeteaseLyricSearchApi();
    final QQMusicLyricSearchApi qqLyricSearch=new QQMusicLyricSearchApi();
    void rememberAgentLinkSongs(List<Song> result) {}
    List<Song> agentSearchCatalog(String q,int n) {return Arrays.asList(new Song("同一歌曲","周杰伦","qq"),new Song("别的歌","方大同","qq"));}
    List<Song> agentRecommendations(String mode,int n,String style) {return Arrays.asList(new Song("同一歌曲","周杰伦","wy"),new Song("推荐新歌","陶喆","wy"));}
'''+bridge+'''
    public static void main(String[] a)throws Exception {
        TestMainBridge t=new TestMainBridge();
        List<Song> hits=t.agentSearchByLyric("忘不了",12);
        if(hits.size()!=3)throw new AssertionError("cross-provider lyric dedup expected 3 got "+hits.size());
        if(!"同一歌曲".equals(hits.get(0).title))throw new AssertionError("wrong lyric hit");
        List<Song> similar=t.agentFindSimilarSongs(new Song("同一歌曲","周杰伦","wy"),"R&B",8);
        if(similar.size()!=2)throw new AssertionError("similar needs 2 unique excluding seed, got "+similar.size());
        if(similar.stream().anyMatch(x->"同一歌曲".equals(x.title)))throw new AssertionError("seed returned");
        if(!t.agentSearchByLyric("",6).isEmpty())throw new AssertionError("empty lyric accepted");
        t.io.shutdownNow();
        System.out.println("V96 MainActivity REAL lyric/similarity methods javac+runtime: 4 PASS");
    }
}
'''
with tempfile.TemporaryDirectory(prefix='v96_bridge_') as folder:
    srcfile=Path(folder)/'TestMainBridge.java';srcfile.write_text(main)
    proc=subprocess.run(['javac','-encoding','UTF-8','-d',folder,str(srcfile)],capture_output=True,text=True,timeout=30)
    if proc.returncode:print(proc.stderr[:10000]);sys.exit(1)
    p=subprocess.run(['java','-cp',folder,'TestMainBridge'],capture_output=True,text=True,timeout=17)
    print(p.stdout+p.stderr)
    if p.returncode:sys.exit(1)
