"""Test actual recommendation UI payload, agent dispatch and preference scope/readback."""
from pathlib import Path
import tempfile
from v152_registry_fixture import fixture, AGENT, ROOT, put, run

with tempfile.TemporaryDirectory() as wd:
    d=Path(wd)
    sources,jar=fixture(d)
    sources.extend(AGENT/(name+'.java') for name in ('AgentRuntime','AgentTask','AgentGoalLoop','AgentPlaylistDraft','AgentSelection','AgentModelClient','AgentNativeWire'))
    sources.extend([ROOT/'tests/FakeMusicEnv.java',ROOT/'tests/AgentTaste162.java',ROOT/'tests/Results171.java'])
    put(d,'com/xingyu/music/agent/AgentConfigStore.java','''package com.xingyu.music.agent;
class AgentConfigStore {
  record Provider(boolean deepSeek, String baseUrl, String model, String apiKey){
      String name(){return "Agnes";}
  }
  Provider snapshot(){return new Provider(false,"https://invalid.invalid/v1","test","");}
}''')
    run(d,sources,jar,'com.xingyu.music.agent.AgentTaste162')

    run(d,sources,jar,'com.xingyu.music.agent.Results171')
