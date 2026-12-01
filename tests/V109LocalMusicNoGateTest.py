"""Compile and run the actual AgentRuntime action gate; protect browser scope."""
from pathlib import Path
import subprocess, tempfile
r=Path(__file__).resolve().parents[1]
s=(r/'app/src/main/java/com/xingyu/music/agent/AgentRuntime.java').read_text(encoding='utf8')
def get_method(token):
    start=s.index('    private static boolean '+token+'(')
    opening=s.index('{',start);depth=1;end=opening+1
    while depth:
        if s[end]=='{':depth+=1
        if s[end]=='}':depth-=1
        end+=1
    return s[start:end]
code='''public final class V109LocalMusicCheck {
'''+get_method('sideEffectAllowed')+'\n'+get_method('containsAny')+'''
 public static void main(String[] args) {
  String[] music={"create_playlist","rename_playlist","delete_playlist","add_songs_to_playlist","remove_songs_from_playlist","reorder_playlist","play_playlist","play_music","playback_control","add_to_queue","edit_play_queue","build_smart_queue","undo_last_music_action","update_taste_preference"};
  for(String name:music) {
   if(!sideEffectAllowed(name,"立即新建一个叫邓紫棋的歌单"))throw new AssertionError(name);
   if(!sideEffectAllowed(name,"把这两首歌曲放到当前正在播放的下一首"))throw new AssertionError(name);
  }
  if(sideEffectAllowed("open_external_browser","我想新建一个歌单"))throw new AssertionError("browser unexpectedly allowed");
  if(!sideEffectAllowed("open_external_browser","打开官网"))throw new AssertionError("browser explicit denied");
  System.out.println("PASS V109: 30 real-runtime gate checks");
 }
}
'''
with tempfile.TemporaryDirectory(prefix='v109-') as d:
    p=Path(d)/'V109LocalMusicCheck.java'; p.write_text(code,encoding='utf8')
    result=subprocess.run(['javac','-encoding','UTF-8','-d',d,str(p)],capture_output=True,text=True,timeout=25)
    assert result.returncode==0,result.stderr
    result=subprocess.run(['java','-cp',d,'V109LocalMusicCheck'],capture_output=True,text=True,timeout=15)
    assert result.returncode==0,result.stderr
    print(result.stdout.strip())
