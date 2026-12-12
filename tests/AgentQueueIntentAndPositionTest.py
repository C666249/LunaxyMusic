from pathlib import Path
import sys, tempfile, subprocess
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
  ck(AgentEvidence.required("添加情歌到下一首，30分钟后停止").containsAll(java.util.Set.of("queue","timer")));
  ck(!AgentEvidence.permits("edit_play_queue","remove","添加情歌到下一首"));
  ck(AgentEvidence.permits("undo_last_music_action","","撤销刚才的操作"));
  ck(AgentEvidence.permits("remember_music_preference","","记住我喜欢R&B音乐"));
  ck(!AgentEvidence.permits("remember_music_preference","","分析我喜欢什么音乐"));
  ck(AgentEvidence.permits("forget_music_memory","","删除音乐记忆"));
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

# This entry is already run before building a signed Stable APK. Preserve the
# existing workflow and require behavior-level checks for the native hotfix.
for suite in ('V152AgentPullTest.py', 'V152MusicUndoTest.py', 'V152AgentRuntimeTest.py', 'V153ToolTraceTest.py',
              'V154QueuePlacementTest.py', 'V154ChoicePanelTest.py', 'V156WorkReceiptTest.py', 'V157NativeWireTest.py', 'ChannelIdentityRegressionTest.py', 'V152StableReleaseManifestTest.py'):
    subprocess.run([sys.executable, str(root/'tests'/suite)], check=True, timeout=120)
