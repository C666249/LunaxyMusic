# Lunaxy Music V138 Stable

Lab 转场资料见 [Lunaxy × FMV 共享元素转场](docs/FMV_SHARED_ELEMENT_TRANSITIONS.md)。

V137 original base with offline wake enrollment & background listener repairs only. See [RELEASE_NOTES_V138.md](RELEASE_NOTES_V138.md). Beta/Stable identities are intentionally isolated.

> **当前交付版：V137 Stable。本版本以 V133 Stable 为原始基线，仅加入已验收的 Agent 语音输入。详情见 [RELEASE_NOTES_V137.md](RELEASE_NOTES_V137.md)。**

> 当前版本：V133 Stable · 仅清理主播放器/迷你播放器 B 光幕底色色谱，见 [RELEASE_NOTES_V133.md](RELEASE_NOTES_V133.md)。

> V132 历史版本说明：暂停时 B 光幕持续流动，详见 RELEASE_NOTES_V132.md。

# Lunaxy Music V126 Stable — 完整源码交付

**V129 历史版本**：`129-stable` · `versionCode=1292` · `applicationId=com.xingyu.music`。

**本轮升级**：[`RELEASE_NOTES_V126.md`](RELEASE_NOTES_V126.md)。恢复旧版纤细爱心；主播放页「更多」将歌曲信息入口改为全览／收纳切换。全览恢复旧版两行五功能分布，上一首／下一首间距缩小至接近旧版；收纳模式三键不变。

**上一轮升级**：[`RELEASE_NOTES_V124.md`](RELEASE_NOTES_V124.md)。主播放页展开五功能后进入“播放列表”，返回列表上一级继续保持展开，不重复展开动画；其余按钮、收藏、加号旋转与 V123 私人电台惯性动画全部保留。

**上一轮升级**：[`RELEASE_NOTES_V123.md`](RELEASE_NOTES_V123.md)。私人电台恢复 V118 卡片抛飞的连续性：不重置来卡起点，延后播放后台工作，两个动画完整结束后再整理堆叠。

**上一轮说明**：[`RELEASE_NOTES_V122.md`](RELEASE_NOTES_V122.md)。主播放页改成私人电台同款三键间距 + 中央凹曲菱形展开五功能，采用 MingCute Regular 开源矢量图标；原收藏粒子／填充与加号旋转动效保留。播放内核、存储及 Agent 工具链未改变。

**安装与构建**：[`BUILD.md`](BUILD.md)；此 ZIP 为源代码交付，尚未完成 Android 设备构建测试。升级 Stable 需保留原签名。

---

# Lunaxy Music V99 Beta

**最新交付说明：[`docs/V99_FINAL_RELEASE.md`](docs/V99_FINAL_RELEASE.md)**。本文件后续内容是旧版本历史记录，并非当前版本配置。

---

# Lunaxy Music V97

详见 `RELEASE_NOTES_V97.md`。

# LunaxyMusic V96 (Beta)

V96: compiler fix and new music assistant tools. See RELEASE_NOTES_V96.md.

# Lunaxy Music V95

**版本：V95 Beta** · 修复 R14 画像分析导致的 `verifyPlaybackChainLock` 构建失败。

- 应用身份（applicationId）：`com.xingyu.music.beta1`
- versionName：`95-beta`
- versionCode：`1011`
- 原有 Stable/Beta 数据库存储路径和历史数据保持不变；未重建数据库。
- 完整修复说明见 [RELEASE_NOTES_V95.md](RELEASE_NOTES_V95.md)。
- Java: 17 / compileSdk 36 / minSdk 26

本轮新增 **Lunaxy Agent**，并完整移除旧 `Lunaxy Voice` 运行时与 UI。Agent 采用 Operit 类似的“模型决策 + App 工具执行 + 结果回灌”架构，但只保留音乐 App 需要的轻量能力。

主要能力：真实读取最近播放与个性化画像、调用每日推荐/私人雷达、四平台曲库搜索、播放控制、公开网页搜索、按需打开外部浏览器、Agent 内语音输入、用户主动开启的后台唤醒。

UI 使用 `AgentPanel + AgentOrbView + FMV-STATUS-001 LifecycleStatusView + SpringMotion`，工具调用过程可视化为“聆听 / 思考 / 调工具 / 完成 / 失败”，不使用无语义转圈。

Agnes 默认使用 OpenAI-compatible：`https://apihub.agnes-ai.com/v1` + `agnes-3.0-flash`。API Key 在 App 内 Agent 设置页填写，并通过 Android Keystore + AES-GCM 加密保存。工具结果/网页内容按不可信数据处理，可见副作用动作还有 App 侧显式意图闸门。详细工具清单、调用规则、Nexa 迁移方式见 [`AGENT_INTEGRATION.md`](AGENT_INTEGRATION.md)。

播放链继续受 `tests/playback-chain-lock.json` 保护；本轮未改动受锁播放方法。当前容器无法解析 `services.gradle.org`，因此没有宣称 APK 编译成功；完整 Python 回归与 Agent 架构测试均已通过。

## Agent R2：语音、执行轨迹与 Markdown

针对部分荣耀/OEM 设备出现的“语音识别暂时不可用 · 12”，R2 不再优先强制 on-device/offline 中文识别，而是使用多级 SpeechRecognizer 兼容链，并在前台听写时暂停后台唤醒，避免抢麦克风。

若希望“露娜希”在系统没有中文离线识别包时也能唤醒：进入 **Lunaxy Agent → 设置 → 训练离线个人唤醒**，按提示连续说 3 次当前唤醒词。训练后后台唤醒改用本机 AudioRecord + MFCC/DTW 声学模板，不依赖 Android SpeechRecognizer；唤醒后再进入兼容语音输入。

Agent 对话中的理解阶段、工具决策、工具参数与结果现在以可展开执行卡呈现；最终回答通过原生 Markdown renderer 显示标题、加粗、列表、代码与链接。执行卡展示的是可观察操作摘要，而不是模型内部私有逐 token 推理。


## Agent R3：生命周期编译热修

Android Studio 实际编译发现 R2 的 `MainActivity.onDestroy()` 仍调用了重构前遗留的 `destroyAgentRecognizer()` 名称，但缺少对应实现。R3 已补齐该方法，并把它绑定到新的 `AgentSpeechRecognizer` 生命周期：销毁 Activity 时会使延迟启动 token 失效、取消当前识别器，并恢复被前台听写暂停的“露娜希”后台唤醒。

此修复只影响 Agent 语音生命周期，不修改受锁播放链。


## Agent R4：紧凑模式与超时恢复

- 默认不再显示思考/规划/工具调用时间线，只保留一个简洁状态提示。
- Agnes 请求不再沿用通用 10 秒 JSON read timeout；Agent 使用现有 timeout-capable HTTP 路径，主请求预算 24 秒、最终整理请求 20 秒。
- 工具规划最多两轮，随后强制进入无工具 finalizer，避免免费模型反复规划造成 timeout。
- 工具已经成功但 Agnes 最终整理超时时，先走轻量 finalizer；仍失败则直接保留并渲染已完成的曲库/推荐/联网结果，不再只丢一个 `timeout`。
- 对话历史和工具结果进入模型前做有界压缩，降低长会话下的请求体积。
- Markdown 富文本、语音输入、离线“露娜希”个人唤醒、Stable/Beta 隔离均保持。


## Agent R5：可视化执行 + 歌单/队列工具

R5 恢复“处理过程”可视化，但不让 Agnes 额外生成思考文本：每轮只创建一张可展开状态卡，实时显示 App 实际发生的理解状态、工具名、参数摘要、成功/失败与结果摘要。可视化本身 **0 次额外模型请求**，R4 的最多两轮工具调用与超时恢复策略全部保留。

新增完整歌单与播放队列能力：读取/创建/改名/删除歌单，向歌单添加或移除歌曲、重排歌单；读取当前播放队列、把若干歌曲插入“接下来”或队尾、删除/移动/切到队列项，以及直接切换并播放某个已保存歌单。搜索/推荐结果会生成会话内 `song_ref`，后续写工具直接引用真实 Song，避免重复搜索与模型编造 ID。

## Agent R8：回到 R5 调用链，只升级 UI

R8 从 R5 直接分叉，冻结 `AgentRuntime / AgentToolRegistry / AgentEnvironment / AgentConfigStore` 的 R5 文件哈希，不继承 R6/R7 的 Agent 执行改动。Agent 入口移动到底部导航中央，但它仍是覆盖式任务层，不成为新的 root tab；首页旧 Agent 工具入口移除。

思考/工具等待状态改用原生 `LatticeLoaderView`：3×3 orbit lattice + 计时器，成功收束为 ✓ 图案、失败收束为 × 图案。AgentPanel 同步调整为更克制的 iOS/macOS 层级与 spring 动画。模型设置页属于 Agent 的子层，系统返回先回聊天，再次返回才关闭 Agent。

详细说明见 `RELEASE_NOTES_AGENT_R8.md` 与 `OPERIT_REFERENCE_R8.md`。


## Agent R9
See `RELEASE_NOTES_AGENT_R9.md`. R9 is a conversation/UI-only iteration; R5 Agent core remains hash-frozen.


## Agent R10

See `RELEASE_NOTES_AGENT_R10.md`. R10 keeps the R5 Tool Calling core frozen while upgrading catalog retrieval accuracy and the floating Agent UI.


## Agent R11
R11 keeps the R5 Agent calling core frozen, fixes direct-play song title taps, removes forced blue link styling, and ports FMV-DISCLOSURE-TODO-001 + FMV-DISCLOSURE-CASCADE-001 for the Agent execution disclosure. See `RELEASE_NOTES_AGENT_R11.md`.


### Music Intelligence 3.0 / R13
本版只对推荐引擎及既有 Agent 推荐接口作受控升级：以未听过的新歌为硬约束、四平台候选、曲风证据、跨平台排重；保留 R11-Hotfix2 消除 Agent 自动滚动的修复，详见 `RELEASE_NOTES_MUSIC_INTELLIGENCE_R13.md`。


## R14 · 音乐智能引擎 3.1 / Taste Analytics

新增真正按近 7/30 天播放、听完、重播、跳过及累计听歌时长计算的歌曲级常听分析；Agent 的既有 `get_recent_listens`、`get_taste_profile` 向后兼容地接入，不动 R5 调用循环。详见 `RELEASE_NOTES_MUSIC_INTELLIGENCE_R14.md`。


## V140 · 全局 Agent 唤醒卡片
见 `RELEASE_NOTES_V140.md`。V138 离线个人唤醒、训练与前台语音输入原样保留。
