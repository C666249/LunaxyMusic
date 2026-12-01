# Lunaxy Agent R10

R10 基于 R9 UI / R5 稳定 Agent 核心。主体 Tool Calling 循环保持冻结，只升级 Agent Search Core 与表现层。

## 搜索准确性
- `AgentRuntime.java` / `AgentToolRegistry.java` / `AgentEnvironment.java` / `AgentConfigStore.java` 哈希保持 R5 冻结值。
- `agentSearchCatalog()` 改为四源并行 + 首轮 8~10 条 + `SearchRanker` + 高置信度提前结束。
- 首轮无法确认 canonical recording 时才扩大到每源 20 条，不增加 Agnes Tool Calling 轮数。
- Provider 结果在本地完成排序，只把 Top-K 返回 Agnes，避免模型上下文膨胀。
- 额外对中文自然表达中的“歌名 + 歌手”证据进行本地加权，并继续沿用 `SearchRanker.recordingQualityBias()` 对 Cover / Live / DJ / 伴奏 / 钢琴版等降权。
- 精确搜歌仍走 Lunaxy 曲库；R10 没有扩大 `web_search` 使用范围，也没有修改 R5 的 Web/Tool 路由 Prompt。

## UI
- Agent Header 与底部 Suggestions + Composer 改为真正浮层，聊天正文可以从其下方滚动经过，不再和正文占同一布局层。
- Agent 背景由纯黑改为低对比雾化深色渐变 + 柔和径向雾团；Light appearance 有对应浅色版本。
- 搜索/推荐工具返回的真实 `Song` 会作为 UI 候选保留；最终回答中出现的歌名自动渲染成 URL 风格蓝色链接。
- 点击歌名直接调用现有 `agentPlaySong()` / `playPickedSong()` 播放，不经过 Agnes，不新增模型请求。
- R9 的 inline Lattice 思考动画、全绿完成态、Todo-style 展开动画、IME-aware composer 保留。

## 冻结核心 SHA-256
- AgentRuntime.java: `936702017a015491d69c240fff0dc2f2abf5301cebe76a5bf4253000a5ba1d16`
- AgentToolRegistry.java: `d2bc21bdc281fb15fbb815b12da217b9df95b86b52bca5e17642183c35cdba88`
- AgentEnvironment.java: `7d5c27386a6aeb67d06c96d53ed428f78f8a8b816de1bd5d2dc7009f6f48ec3b`
- AgentConfigStore.java: `09cc3a4e5d9f1497d88295f34e5fb9ec316fa0ab708c8de20b1e98362d7d25bb`

## 验证
- 30 个 Python regression 文件全部 PASS（含 R10 专项）。
- Playback Chain Lock PASS。
- 修改 Java 文件 bare `javac -proc:none` 未发现 Java 语法/解析类错误。
- 当前执行环境仍无法解析 `services.gradle.org`，因此没有宣称完成 Gradle Android 真编译。
