"""Run the actual tool label mapping for playback and favorites on the JVM."""
from pathlib import Path
import tempfile
from v152_registry_fixture import fixture, ROOT, put, run

main = ROOT / 'app/src/main/java/com/xingyu/music/ui/AgentPanel.java'
mirror = ROOT / 'qa/android-project/app/src/main/java/com/xingyu/music/ui/AgentPanel.java'
def friendly_tool_source(path):
    source = path.read_text(encoding='utf-8')
    return source[source.index('    private static String friendlyTool(String name, String receiptOrArgs) {'):source.rindex('}')]

labels = friendly_tool_source(main)
assert labels == friendly_tool_source(mirror), 'Trace labels must match the Android QA mirror'

with tempfile.TemporaryDirectory() as path:
    _, jar = fixture(Path(path))
    put(path, 'com/xingyu/music/ui/TraceLabels.java', '''package com.xingyu.music.ui;
import org.json.JSONObject;
class TraceLabels {
    private static void label(String tool, String evidence, String expect) {
        String found = friendlyTool(tool, evidence);
        if (!expect.equals(found)) throw new AssertionError(tool + ": " + found);
    }
    public static void main(String[] argv) {
        label("play_selected_track", null, "播放已选歌曲");
        label("edit_play_queue", "{\\"action\\":\\"play_at\\"}", "播放队列指定位置");
        label("edit_play_queue", "{\\"action\\":\\"move\\"}", "编辑播放队列");
        label("get_favorites", null, "读取本机收藏");
        label("add_to_favorites", null, "加入收藏");
        label("add_to_favorites", "{", "加入收藏");
        System.out.println("PASS: six production queue playback and favorite trace labels");
    }
''' + labels + '}')
    run(path, [], jar, 'com.xingyu.music.ui.TraceLabels')
