from pathlib import Path
import sys,tempfile,subprocess
root=Path(sys.argv[1]) if len(sys.argv)>1 else Path(__file__).resolve().parents[1]
s=(root/'app/src/main/java/com/xingyu/music/agent/AgentRuntime.java').read_text()
start=s.index('    private static boolean sideEffectAllowed(')
end=s.index('    private static String preview(',start)
body=s[start:end]
helper_start=s.index('    private static boolean containsAny(')
helper_brace=s.index('{',helper_start)
depth=1;helper_end=helper_brace+1
while depth:
    if s[helper_end]=='{':depth+=1
    elif s[helper_end]=='}':depth-=1
    helper_end+=1
body+='\n'+s[helper_start:helper_end]
code='''public class TestAgentIntent {
'''+body+'''
    static void chk(boolean c,String why){if(!c)throw new AssertionError(why);}
    public static void main(String[] args){
        for(String name:new String[]{"create_playlist", "rename_playlist", "delete_playlist",
                 "add_songs_to_playlist", "remove_songs_from_playlist", "reorder_playlist",
                 "get_play_queue", "add_to_queue", "edit_play_queue", "build_smart_queue",
                 "undo_last_music_action", "update_taste_preference", "play_music",
                 "playback_control", "play_playlist"}) {
            chk(sideEffectAllowed(name, "立即新建一个叫邓紫棋的歌单"), "local music action rejected: " + name);
            chk(sideEffectAllowed(name, "把这两首挪到当前下一首"), "local music action incorrectly gated: " + name);
        }
        chk(!sideEffectAllowed("open_external_browser", "分析我最近喜欢的歌"), "unexpected browser open");
        chk(sideEffectAllowed("open_external_browser", "打开官方网站"), "explicit browser navigation denied");
        System.out.println("PASS V109 local music operations without second-step consent + browser boundary");
    }
}
'''
with tempfile.TemporaryDirectory(prefix='v96_intent_') as td:
    java=Path(td)/'TestAgentIntent.java';java.write_text(code)
    c=subprocess.run(['javac','-encoding','UTF-8','-d',td,str(java)],text=True,capture_output=True,timeout=20)
    if c.returncode:print(c.stderr[:9000]);sys.exit(1)
    r=subprocess.run(['java','-cp',td,'TestAgentIntent'],text=True,capture_output=True,timeout=12)
    print(r.stdout+r.stderr)
    sys.exit(r.returncode)
