from pathlib import Path
import tempfile,subprocess
root=Path(__file__).resolve().parents[1]
p=root/'app/src/main/java/com/xingyu/music/agent'
with tempfile.TemporaryDirectory() as d:
    t=Path(d)/'EvidenceCheck.java'
    t.write_text('''package com.xingyu.music.agent;
class EvidenceCheck {
 static void ck(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
  ck(AgentEvidence.required("帮我播放周杰伦的晴天").contains("play"));
  ck(AgentEvidence.required("暂停音乐").contains("control"));
  ck(AgentEvidence.required("加入播放队列").contains("queue"));
  ck(AgentEvidence.required("怎么播放音乐").isEmpty());
  ck(AgentEvidence.claimsAction("已经为你播放歌曲"));
  ck(AgentEvidence.decode("你好🌱".getBytes(java.nio.charset.StandardCharsets.UTF_8)).equals("你好🌱"));
  try{AgentEvidence.decode(new byte[]{(byte)255});throw new AssertionError();}catch(IllegalStateException expected){}
  AgentEvidence.checkFinish("stop",false);AgentEvidence.checkFinish("tool_calls",true);
  ck(AgentEvidence.permits("play_music","","放周杰伦的晴天"));
  ck(!AgentEvidence.permits("play_music","","推荐几首歌"));
  ck(!AgentEvidence.permits("playback_control","next","暂停音乐"));
  ck(AgentEvidence.permits("playback_control","pause","暂停音乐"));
  ck(!AgentEvidence.playbackReady(true,true,"song","",true,true,"song",300,"song",100));
  ck(!AgentEvidence.playbackReady(true,false,"other","",true,true,"song",300,"other",100));
  ck(!AgentEvidence.playbackReady(true,false,"song","",true,true,"song",100,"song",100));
  ck(AgentEvidence.playbackReady(true,false,"song","",true,true,"song",300,"song",100));
  ck(!AgentEvidence.playbackReady(true,false,"song","error",true,true,"song",300,"song",100));
  ck(AgentEvidence.playbackReady(true,false,"song","",false,false,"song",100,"",-1));
  ck(AgentEvidence.expectedQueue(java.util.List.of("a","b","c"),java.util.List.of("x","y"),0,-1).equals(java.util.List.of("a","x","y","b","c")));
  ck(AgentEvidence.expectedQueue(java.util.List.of("a","b","c"),java.util.List.of("c"),0,1).equals(java.util.List.of("a","c","b")));
  for(String reason:new String[]{"length","content_filter","stop"})try{AgentEvidence.checkFinish(reason,true);throw new AssertionError();}catch(IllegalStateException expected){}
 }
}''',encoding='utf-8')
    subprocess.run(['javac','-encoding','UTF-8','-d',d,str(p/'AgentEvidence.java'),str(t)],check=True)
    subprocess.run(['java','-cp',d,'com.xingyu.music.agent.EvidenceCheck'],check=True)
runtime=(p/'AgentRuntime.java').read_text()
registry=(p/'AgentToolRegistry.java').read_text()
main=(p.parent/'MainActivity.java').read_text()
assert 'evidenceAnswer(receipts,required,verified)' in runtime
assert 'verified.containsAll(required)' in runtime
assert 'AgentEvidence.checkFinish' in runtime
assert 'awaitPlayback(song.key(),true' in registry
assert 'AgentEvidence.playbackReady' in registry and 'preparing' in registry
assert 'sameRecordings(p.after,after)' in registry
assert 'first-cursor!=p.receipt.optInt("requested_upcoming_number",-1)' in registry
assert 'task.get(1500L' in main and 'task.cancel(false)' in main
assert 'new AgentSemanticGlyph' in (p.parent/'ui/AgentToolTimelineRow.java').read_text()
print('PASS: V144 Agent policy, response completion and native receipt contracts')
