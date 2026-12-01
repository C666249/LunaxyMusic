# Lunaxy Agent R2 — Voice / Trace / Markdown

日期：2026-10-07

## 修复 1：语音输入错误 12/13

R1 在 Android 12+ 检测到 on-device recognizer 后会优先使用本地识别器，并强制 `zh-CN + EXTRA_PREFER_OFFLINE`。部分 OEM/荣耀系统虽然暴露本地识别服务，但没有对应中文离线语言包，因此会直接返回 `SpeechRecognizer` error 12/13。

R2 新增 `AgentSpeechRecognizer`：

1. 先使用系统/厂商 RecognitionService + `zh-CN`；
2. 若返回 12/13/14，自动去掉语言约束；
3. 再尝试 OEM 兼容 `zh_CN`；
4. 最后才尝试 on-device recognizer；
5. 不再强制 `EXTRA_PREFER_OFFLINE`；
6. 后台唤醒与前台语音输入通过 `ACTION_PAUSE / ACTION_RESUME` 主动交接麦克风，避免两个 recognizer 抢占音频设备。

## 修复 2：Operit 风格个人离线唤醒

对照 Operit 的 `PersonalWakeListener / PersonalWakeFeatureExtractor / PERSONAL_TEMPLATE` 架构，在 Lunaxy 中加入不依赖 Android 中文语言包的个人唤醒模式：

- `AudioRecord` 16 kHz mono；
- 动态能量 VAD；
- MFCC + delta + delta2 声学特征；
- DTW 相似度匹配；
- 三次本地模板训练；
- 模板只存 App 私有 SharedPreferences，不发送给 Agnes；
- 训练达到 2 个以上模板后后台唤醒自动优先走个人模板模式；未训练时保留系统 SpeechRecognizer 兼容 fallback。

Agent 设置新增“训练离线个人唤醒 · x/3”和“清除个人唤醒模板”。

## 修复 3：Agent 执行轨迹可视化

新增 `AgentTraceCard`，把可观察执行过程做成可点击展开的时间线：

- 理解请求；
- 规划下一步；
- 为什么决定调用某工具；
- 工具名与完整参数；
- 工具运行状态；
- 工具完整 JSON 结果；
- 根据结果继续规划；
- 整理最终答案。

这里展示的是可审计执行摘要与真实工具 I/O，不显示模型私有逐 token chain-of-thought。

## 修复 4：Markdown 富文本

新增纯原生 `MarkdownRenderer`，不增加新的 Gradle/WebView 依赖。Agent 最终回复支持：

- `#` 标题；
- `**bold**` 加粗；
- `*italic*` 斜体；
- 无序列表；
- 引用；
- 行内代码与 fenced code；
- `[label](https://...)` 可点击链接。

不再直接显示 `**`、反引号等原始 Markdown 符号。

## 验证

- `tests/*.py`: 27 个测试文件通过。
- `AgentArchitecturePolicyTest`: 30 项通过。
- `AgentVoiceTraceMarkdownRegressionTest`: 14 项通过。
- `PlaybackChainLockTest`: 通过，受锁播放链未改。
- Agent voice/wake 新增类通过 Android-like javac stub compile。
- MarkdownRenderer / AgentTraceCard 通过 UI javac stub compile。
- 当前容器仍无法解析 `services.gradle.org`，因此未在本容器宣称真实 Gradle APK 构建成功；需要 Android Studio / GitHub Actions 完成最终 Android 编译。
