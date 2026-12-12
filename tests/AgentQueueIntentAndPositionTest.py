from pathlib import Path
import tempfile, subprocess
root=Path(__file__).resolve().parents[1]
p=root/'app/src/main/java/com/xingyu/music/agent'
with tempfile.TemporaryDirectory() as d:
    f=Path(d)/'Check.java'
    f.write_text('''package com.xingyu.music.agent;
class Check {
 static void ck(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
  ck(AgentEvidence.required("添加情歌、我们俩到下一首").equals(java.util.Set.of("queue")));
  ck(AgentEvidence.required("当前的播放列表有什么").isEmpty());
  ck(AgentEvidence.required("查看我当前的播放歌单是什么").isEmpty());
  ck(AgentEvidence.permits("add_to_queue","","把晴天插到轨迹后面"));
  ck(!AgentEvidence.permits("playback_control","next","添加情歌到下一首"));
  ck(AgentEvidence.required("下一首").contains("control"));
  ck(AgentEvidence.required("不要加入播放队列").isEmpty());
  ck(AgentQueuePlacement.upcoming(3,2,8)==5);
  ck(AgentQueuePlacement.anchor(java.util.List.of("a","b","c"),"b")==2);
  try{AgentQueuePlacement.anchor(java.util.List.of("a","a"),"a");throw new AssertionError();}catch(IllegalArgumentException expected){}
  try{AgentQueuePlacement.upcoming(8,2,5);throw new AssertionError();}catch(IllegalArgumentException expected){}
  ck(AgentEvidence.expectedQueue(java.util.List.of("a","b","c"),java.util.List.of("x","y"),0,2).equals(java.util.List.of("a","b","x","y","c")));
 }
}''',encoding='utf-8')
    subprocess.run(['javac','-encoding','UTF-8','-d',d,str(p/'AgentEvidence.java'),str(p/'AgentQueuePlacement.java'),str(f)],check=True)
    subprocess.run(['java','-cp',d,'com.xingyu.music.agent.Check'],check=True)
print('PASS: Agent read/write intent and queue positions')
