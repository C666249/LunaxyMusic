"""Simulate provider responses at the HTTP boundary. Real Java runtime, registry and checkpoints."""
from pathlib import Path
import tempfile
from v152_registry_fixture import fixture, AGENT, ROOT, put, run

with tempfile.TemporaryDirectory() as wd:
    d=Path(wd)
    sources,jar=fixture(d)
    sources.extend([AGENT/'AgentRuntime.java', AGENT/'AgentTask.java', AGENT/'AgentGoalLoop.java', AGENT/'AgentPlaylistDraft.java', AGENT/'AgentSelection.java', ROOT/'tests/FakeMusicEnv.java', ROOT/'tests/AgentQueuePreview162.java', ROOT/'tests/AgentReplay152.java', ROOT/'tests/AgentReplay153.java',ROOT/'tests/AgentChoiceReplay154.java', ROOT/'tests/AgentChoiceReplay155.java', ROOT/'tests/AgentReplay156.java', ROOT/'tests/AgentPlanner156.java'])
    put(d,'com/xingyu/music/agent/AgentConfigStore.java','''package com.xingyu.music.agent;
class AgentConfigStore {
  record Provider(String apiKey,String model,String name){String baseUrl(){return testBaseUrl;}}
  static String testKey="mock",testBaseUrl="mock://local",testModel="test";
  Provider snapshot(){return new Provider(testKey,testModel,"stub");}
}''')
    put(d,'com/xingyu/music/agent/AgentModelClient.java','''package com.xingyu.music.agent;
import org.json.*;import java.util.*;
class AgentModelClient {
  static final Deque<JSONObject> scripted=new ArrayDeque<>();
  static final List<JSONObject> requests=new ArrayList<>();
  interface Guard { void check() throws InterruptedException; }
  void beginTurn(Guard guard){}
  int requests(){return requests.size();}
  void allowRetry(boolean safe){}
  void probe(AgentConfigStore.Provider p,int timeout){throw new AssertionError("unexpected probe");}
  JSONObject complete(AgentConfigStore.Provider p,JSONObject payload,int timeout) throws Exception{
    requests.add(new JSONObject(payload.toString()));
    if(scripted.isEmpty())throw new AssertionError("extra model call: "+requests.size());
    JSONObject reply=scripted.removeFirst();
    if(reply.has("timeout"))throw new java.net.SocketTimeoutException();
    return new JSONObject().put("choices",new JSONArray().put(new JSONObject().put("message",reply)
        .put("finish_reason",reply.has("tool_calls")?"tool_calls":"stop")));
  }
}''')
    run(d,sources,jar,'com.xingyu.music.agent.AgentQueuePreview162')
    run(d,sources,jar,'com.xingyu.music.agent.AgentReplay152')
    run(d,sources,jar,'com.xingyu.music.agent.AgentReplay153')
    run(d,sources,jar,'com.xingyu.music.agent.AgentChoiceReplay154')
    run(d,sources,jar,'com.xingyu.music.agent.AgentChoiceReplay155')
    run(d,sources,jar,'com.xingyu.music.agent.AgentReplay156')
    run(d,sources,jar,'com.xingyu.music.agent.AgentPlanner156')
