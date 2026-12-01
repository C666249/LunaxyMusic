# Lunaxy Agent R4 — Compact & Timeout Recovery

- Agent UI returns to result-first mode: no planning/tool-call timeline cards.
- Keeps one compact status line: processing / fetching information / composing result.
- Agent-specific Chat Completions path now uses the existing timeout-capable HTTP primitive with a 24s read budget, without modifying playback-network code.
- Tool planning capped at two rounds to reduce free-model latency and rate-limit pressure.
- After two tool rounds, a smaller no-tools finalizer is used to force a final answer.
- If Agnes times out after Lunaxy tools already succeeded, the runtime first retries with the compact finalizer, then falls back to the completed structured tool result instead of discarding it and showing only `timeout`.
- Tool-result payload and retained conversation history are bounded to reduce request size.
- Markdown rich rendering, voice fixes, offline personal wake, and Stable/Beta separation remain unchanged.
