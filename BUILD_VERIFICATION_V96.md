# V96 构建与主干保护核验

**源码版本：V96**。Stable 及 Beta applicationId 相互独立。

## 已验证
- 新增 `MainActivity` JSON import 及真实歌词/相似歌曲方法的 Java 编译与行为（4 项）。
- 原生 Agent Registry / Environment 接口的 Java 编译与工具行为（10 项）。
- 真实 AgentRuntime 副作用意图判断（7 项）。
- Playback Chain Lock 清单中的全部 61 条文件/方法哈希。
- R5/R13 的 AgentRuntime 主执行方法均与 V95 基线逐字一致；`PersonalizationStore` / `PlaybackService` 等保护文件逐字一致。
- 聊天仅在追加用户消息后自动滚动一次；工具进度、思考、回答不触发。
- 全量 Python 回归（请在有 Python3/JDK 的本机运行 `python tests/V96AgentToolsJavaIntegrationTest.py` 等）。

## 尚未完成
- 本执行环境无 Android SDK、Gradle 9.5 分发包，因此**未执行**完整 `:app:compileDebugJavaWithJavac` 或 APK 设备安装。
- 网易云 / QQ 歌词接口及在线试听仍依赖实际网络、平台接口与版权状态。
- `find_similar_songs` 是元数据/画像混合召回，不是经音频 BPM、律动提取的声学相似推荐。

## Android Studio 建议
1. 先将 **V96 Beta** 导入 Android Studio，使用 `:app:assembleDebug` 真正编译。
2. 验证 `verifyPlaybackChainLock`、`compileDebugJavaWithJavac`、安装、歌名播放、歌词查找、智能队列预览/提交/撤销。
3. 最后再考虑升级 Stable，勿卸载 Stable 或清除应用数据。

## 为什么不宣称 APK 已完成构建
局部 Java/回归测试无法覆盖 Android SDK/AGP 的完整构建，V95 的 `MainActivity` 导入错误就是前车之鉴。本版增加了主类方法类型/导入专项检查，但仍将真机构建验证清楚列为待办。
