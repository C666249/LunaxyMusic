"""Exercise real HTTP client, wire decoder, runtime, registry and checkpoints; fake HTTPS and device only."""
from pathlib import Path
import tempfile
from v152_registry_fixture import fixture, AGENT, ROOT, put, run

with tempfile.TemporaryDirectory() as wd:
    d=Path(wd)
    sources,jar=fixture(d)
    sources.extend(AGENT/(name+'.java') for name in ('AgentRuntime','AgentTask','AgentGoalLoop','AgentPlaylistDraft','AgentSelection','AgentModelClient','AgentNativeWire'))
    sources.extend([ROOT/'tests/FakeMusicEnv.java', ROOT/'tests/AgentNativeWire157.java', ROOT/'tests/AgentTruncation160.java', ROOT/'tests/AgentQueueReceipt161.java'])
    put(d,'com/xingyu/music/agent/AgentConfigStore.java','''package com.xingyu.music.agent;
class AgentConfigStore {
  record Provider(boolean deepSeek, String baseUrl, String model, String apiKey){
      String name(){return deepSeek?"DeepSeek":"Agnes";}
  }
  Provider selected=new Provider(false,"https://apihub.agnes-ai.com/v1","agnes-3.0-flash","mock-key");
  Provider snapshot(){return selected;}
}''')
    run(d,sources,jar,'com.xingyu.music.agent.AgentNativeWire157')
    run(d,sources,jar,'com.xingyu.music.agent.AgentTruncation160')
    run(d,sources,jar,'com.xingyu.music.agent.AgentQueueReceipt161')
