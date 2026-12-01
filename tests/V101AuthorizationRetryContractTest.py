"""Compile the REAL Runtime gate + V101 confirmation text and verify scoped retry authorization."""
from pathlib import Path
import subprocess,tempfile
r=Path(__file__).resolve().parents[1]
s=(r/'app/src/main/java/com/xingyu/music/agent/AgentRuntime.java').read_text()
m=(r/'app/src/main/java/com/xingyu/music/MainActivity.java').read_text()
def method(source,needle):
 start=source.index(needle)
 opening=source.index('{',start)
 dep=1;i=opening+1
 while dep:
  dep+=(source[i]=='{')-(source[i]=='}');i+=1
 return source[start:i]
gate=method(s,'    private static boolean sideEffectAllowed(')
helper=method(s,'    private static boolean containsAny(')
retry=method(m,'    private String authorizationRetryInstruction(').replace('private String authorizationRetryInstruction(', 'private static String authorizationRetryInstruction(')
test='''public class Gate101 {
'''+gate+'\n'+helper+'\n'+retry+'''
 public static void main(String[] args){
  String[] names={"add_songs_to_playlist","remove_songs_from_playlist","edit_play_queue","add_to_queue","build_smart_queue"};
  for(String name:names) {
    if(!sideEffectAllowed(name,"这几首歌挺不错"))throw new AssertionError("V109 unwanted keyword authorization check: "+name);
    if(!sideEffectAllowed(name,"立即把这些歌加进去"))throw new AssertionError("V109 music action denied: "+name);
  }
  for(String name:new String[]{"create_playlist","rename_playlist","delete_playlist","play_music","play_playlist","undo_last_music_action"}){
    if(!sideEffectAllowed(name,"立即新建一个叫邓紫棋的歌单"))throw new AssertionError("V109 music action denied: "+name);
  }
  if(sideEffectAllowed("open_external_browser","这几首歌挺不错"))throw new AssertionError("browser implicit permission");
  if(!sideEffectAllowed("open_external_browser","打开网页"))throw new AssertionError("browser requested but denied");
  System.out.println("PASS V109 music actions no second authorization, external browser still gated");
 }
}'''
with tempfile.TemporaryDirectory() as temp:
 p=Path(temp)/'Gate101.java';p.write_text(test,encoding='utf8')
 cp=subprocess.run(['javac','-encoding','UTF-8','-d',temp,str(p)],capture_output=True,text=True,timeout=25)
 assert cp.returncode==0,cp.stderr
 r=subprocess.run(['java','-cp',temp,'Gate101'],capture_output=True,text=True,timeout=15)
 assert r.returncode==0,r.stderr
 print(r.stdout.strip())
