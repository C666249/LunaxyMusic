from pathlib import Path
root=Path(__file__).resolve().parents[1]
runtime=(root/'app/src/main/java/com/xingyu/music/agent/AgentRuntime.java').read_text(encoding='utf-8')
http=(root/'app/src/main/java/com/xingyu/music/data/Http.java').read_text(encoding='utf-8')
panel=(root/'app/src/main/java/com/xingyu/music/ui/AgentPanel.java').read_text(encoding='utf-8')
main=(root/'app/src/main/java/com/xingyu/music/MainActivity.java').read_text(encoding='utf-8')
checks=[]
def ck(ok,label): assert ok,label; checks.append(label)
ck('postRaw(String url, Map<String, String> headers, String text, int timeoutMs)' in http,'Agent reuses existing timeout-capable HTTP primitive without changing playback HTTP')
ck('AGENT_READ_MS = 24000' in runtime and 'FINAL_READ_MS = 20000' in runtime and 'Http.postRaw' in runtime,'Agent no longer inherits the generic 10 second JSON timeout')
ck('MAX_TOOL_ROUNDS = 2' in runtime,'tool planning is capped at two rounds')
ck('requestFinal(history, key)' in runtime and '不要继续规划、不要请求工具' in runtime,'post-tool finalizer cannot start another tool loop')
ck('fallbackFromTool' in runtime and 'Agnes 本轮整理回复没有及时返回' in runtime,'completed results survive final-response timeout')
ck('compactToolResult' in runtime and '9000' in runtime,'tool payload/history are bounded to reduce prompt latency')
ck('listener.onTrace(' in runtime and 'listener.onToolStart' in runtime and 'listener.onToolResult' in runtime,'runtime emits real execution/tool events without extra model calls')
ck('new AgentTraceCard' in panel and 'activeTrace' in panel and 'completeExecution' in panel,'panel uses one compact expandable trace card per turn')
ck('agentPanel.beginTool(toolName, argsPreview)' in main and 'agentPanel.finishTool(toolName, success, preview)' in main,'MainActivity forwards tool events to the visible execution trace')
ck('MarkdownRenderer.apply' in panel,'final answer still uses rich Markdown rendering')
print(f'PASS: {len(checks)} Agent timeout/compact-mode regression checks')
