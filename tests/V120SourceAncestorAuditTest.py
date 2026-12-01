"""Ensure every V119 Java source outside six approved V120 files is byte-stable."""
import hashlib,json
from pathlib import Path
root=Path(__file__).resolve().parents[1]
old=json.loads((root/'tests/baselines/V119_all_app_java_sha256.json').read_text())
allowed={'MainActivity.java','agent/AgentEnvironment.java','agent/AgentRuntime.java','agent/AgentToolRegistry.java','playback/PlaybackService.java','ui/PrivateRadioDeckView.java'}
src=root/'app/src/main/java/com/xingyu/music'
changed=[]
for k,digest in old.items():
    actual=hashlib.sha256((src/k).read_bytes()).hexdigest()
    if digest != actual: changed.append(k)
assert set(changed)==allowed,(set(changed)^allowed)
agent=(src/'agent/AgentToolRegistry.java').read_text()
a=agent.index('        add("set_listening_mode",')
b=agent.index('        add("list_playlists",',a)
digest=hashlib.sha256((agent[:a]+agent[b:]).encode()).hexdigest()
assert digest == old['agent/AgentToolRegistry.java'],'Original Agent tools changed'
rt=(src/'agent/AgentRuntime.java').read_text()
added='                + "用户要求常规/沉浸听歌模式时调用 set_listening_mode；用户要求几分钟后停止、睡眠定时时调用 set_sleep_timer，不凭空宣称已设置。"\n'
assert rt.count(added)==1
assert hashlib.sha256(rt.replace(added,'').encode()).hexdigest() == old['agent/AgentRuntime.java'],'Agent runtime changed unexpectedly'
print('PASS V120 immutable ancestor: 145 unchanged, 6 intended, legacy tools/prompt preserved')
