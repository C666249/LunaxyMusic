## V122 最新验证

本轮最新验收范围与通过项见 `V122_VALIDATION_REPORT.md`，优先使用 `tests/V122PlayerCascadeRegressionTest.py` 检查本轮效果。

---

# SELF_TEST — V92.9.22 Agent Edition

Before release:

1. Run every `tests/*.py` test.
2. Run `tests/PlaybackChainLockTest.py`.
3. Verify AndroidManifest contains `.agent.AgentVoiceWakeService` and contains no `.voice.VoiceAssistantService`.
4. Verify `app/src/main/java/com/xingyu/music/voice` does not exist.
5. Verify all 9 Agent tools exist in `AgentToolRegistry`.
6. Verify `AgentRuntime` sends `tools` with `tool_choice=auto` and returns every tool result as role=`tool` before the next model round.
7. Verify side-effect tools are app-side gated by explicit user intent.
8. Device test: Agent text prompt, recent-listen analysis, private radar, R&B catalog search, play request, web search, browser open, mic input, wake word.
9. Device test: rapid Agent open/close, Back hierarchy, dark/月白, Reduced Motion, offline/no-key/401/429/no-speech failure states.

Real Android build status must be reported separately from static tests.


## Agent R2 additional checks

10. Run `tests/AgentVoiceTraceMarkdownRegressionTest.py` and require all checks PASS.
11. Device STT: verify `zh-CN` unsupported does not immediately surface error 12; compatibility fallback continues automatically.
12. Wake word: train 3 personal templates for “露娜希”, enable wake listening, lock/leave the Agent page, then verify wake → foreground handoff → command dictation.
13. Verify foreground dictation pauses background wake microphone ownership and resumes it after completion/cancel/error.
14. Verify assistant Markdown renders bold/lists/links/code instead of showing raw markers.
15. Verify execution trace cards expand/collapse and expose observable stage summary, tool arguments, and tool results without exposing private chain-of-thought.


## Agent R3 compile-lifecycle check

16. Verify `MainActivity` declares `private void destroyAgentRecognizer()` and `onDestroy()` calls it.
17. Verify the method invalidates `agentVoiceGeneration` and delegates to `cancelAgentSpeechSession(true)` so pending STT start is cancelled and wake handoff is restored.


## Agent R4 (2026-10-07)
Compact result-first UI; hidden tool/plan trace; Agent-specific 24s read timeout; max two tool rounds; no-tools finalizer; successful-tool fallback on Agnes timeout.


## Agent R5 checks

18. Run `tests/AgentPlaylistQueueToolsRegressionTest.py`; require every capability check PASS.
19. Verify one and only one `处理过程` card is created per user turn; it must update live and expand to show tool args/result previews.
20. Verify trace rendering does not add any HTTP/model request and `MAX_TOOL_ROUNDS` remains 2.
21. Device test: create/rename/delete a test playlist; add/remove/reorder tracks through Agent.
22. Device test: add 3 searched tracks to `next`, add tracks to queue end, move/remove queue items, and `play_playlist` to replace the queue.
23. Verify all mutation/play tools are rejected when the user did not explicitly request the side effect.
