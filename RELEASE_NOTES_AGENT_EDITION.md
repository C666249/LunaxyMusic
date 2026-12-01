# Lunaxy Music V92.9.22 · Agent Edition

本版以 V92.9.22 Stable 为唯一基线，不改变 applicationId / versionCode / versionName，重点把旧 Lunaxy Voice 替换为统一 Lunaxy Agent。

## 新增

- OpenAI-compatible 原生 tool-calling loop，默认适配 Agnes。
- 9 个音乐/播放/网页工具：最近常听、口味画像、每日推荐/私人雷达、四平台搜索、播放、当前播放、播放控制、网页搜索、外部浏览器。
- Agent 全屏玻璃 UI、Agent Orb 状态机、FMV-STATUS-001 工具生命周期反馈、SpringMotion 页面开合。
- Agent 内语音输入与用户主动开启的前台语音唤醒。
- Android Keystore + AES-GCM 保存模型 API Key。
- 副作用动作显式意图闸门、网页/工具提示注入防护、Agnes 瞬时错误有限重试。
- GitHub Actions debug APK 构建工作流。

## 移除

- 旧 `com.xingyu.music.voice` 运行时。
- 旧 Voice 浮层/Orb/Glass UI 与 Manifest service。
- 已失效的 Voice 专用回归用例。

## 保持不变

- 受 `tests/playback-chain-lock.json` 保护的核心播放链。
- Stable 包名与版本身份。
- 现有本地历史、收藏、歌单与个性化数据。

## 验证

- Python 全量回归：PASS。
- Agent 架构策略检查：PASS。
- Playback-chain lock：PASS。
- AgentRuntime/ToolRegistry Android-like JSON 语义 javac 桩编译：PASS。
- 当前执行环境无法解析 `services.gradle.org`，因此未宣称本地 APK 构建成功；仓库已附 Actions 工作流。
