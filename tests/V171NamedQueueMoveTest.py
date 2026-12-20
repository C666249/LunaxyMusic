"""Real Agent runtime, scoped tool registry and journal; fake native player and no model calls."""
from pathlib import Path
from tempfile import TemporaryDirectory
from v152_registry_fixture import fixture, AGENT, ROOT, put, run

with TemporaryDirectory() as directory:
    d=Path(directory)
    sources,jar=fixture(d)
    sources.extend(AGENT/(name+'.java') for name in ('AgentRuntime','AgentTask','AgentGoalLoop','AgentPlaylistDraft',
          'AgentSelection','AgentModelClient','AgentNativeWire','AgentFollowUpAuthorization'))
    sources.extend([AGENT.parent/'data/AgentGenreCatalog.java', ROOT/'tests/FakeMusicEnv.java',
                    ROOT/'tests/AgentNativeWire157.java', ROOT/'tests/NamedQueueMove171.java'])
    put(d,'com/xingyu/music/agent/AgentConfigStore.java','''package com.xingyu.music.agent;
class AgentConfigStore {
    record Provider(boolean deepSeek,String baseUrl,String model,String apiKey) {
        String name(){return deepSeek ? "DeepSeek" : "Agnes";}
    }
    Provider selected=new Provider(false,"https://example.test/v1","fixture","mock-key");
    Provider snapshot(){return selected;}
}''')
    run(d,sources,jar,'com.xingyu.music.agent.NamedQueueMove171')
