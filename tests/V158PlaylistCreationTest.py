"""Exercise production native tool calls + LibraryStore. Fake HTTPS, Android preferences and catalog only."""
from pathlib import Path
import tempfile
from v152_registry_fixture import fixture, AGENT, ROOT, put, run

with tempfile.TemporaryDirectory() as wd:
    d=Path(wd)
    sources,jar=fixture(d)
    sources.extend(AGENT/(name+'.java') for name in ('AgentRuntime','AgentTask','AgentGoalLoop','AgentPlaylistDraft','AgentSelection','AgentModelClient','AgentNativeWire'))
    sources.extend([ROOT/'tests/FakeMusicEnv.java', ROOT/'tests/AgentNativeWire157.java'])
    put(d,'com/xingyu/music/agent/AgentConfigStore.java','''package com.xingyu.music.agent;
class AgentConfigStore {
  record Provider(boolean deepSeek, String baseUrl, String model, String apiKey){
      String name(){return deepSeek?"DeepSeek":"Agnes";}
  }
  Provider selected=new Provider(false,"https://apihub.agnes-ai.com/v1","agnes-3.0-flash","mock-key");
  Provider snapshot(){return selected;}
}''')
    sources.extend([AGENT.parent/'data/LibraryStore.java', ROOT/'tests/PlaylistCreation158.java'])
    put(d,'com/xingyu/music/data/PersonalizationStore.java','''package com.xingyu.music.data;
public class PersonalizationStore {
 public PersonalizationStore(android.content.Context context) {}
 public static final int PLAYLIST_REMOVE=0,PLAYLIST_ADD=1,FAVORITE_REMOVE=2,FAVORITE_ADD=3;
 public void recordLibraryEvent(com.xingyu.music.model.Song song,int kind){}
}''')
    run(d,sources,jar,'com.xingyu.music.agent.PlaylistCreation158')
    sources.extend([AGENT.parent/'data/AgentGenreCatalog.java', AGENT/'AgentFollowUpAuthorization.java', ROOT/'tests/AgentRecommendation160.java'])
    run(d,sources,jar,'com.xingyu.music.agent.AgentRecommendation160')
    sources.append(ROOT/'tests/AgentPlaylistPicker161.java')
    run(d,sources,jar,'com.xingyu.music.agent.AgentPlaylistPicker161')
    sources.append(ROOT/'tests/AgentPlaylistTimer162.java')
    run(d,sources,jar,'com.xingyu.music.agent.AgentPlaylistTimer162')
