# V103 Stable 源码验证记录

- 基线：V101 Beta 原始 ZIP 的正式功能代码；Stable 在同步 V101 完整 Agent 功能后恢复正式渠道包名/图标与服务事件命名。
- Agent 背景：AgentFogBackdrop.java 与 V101 Beta 原版 SHA256 完全一致。
- 源码级回归：47 项原有 Python 测试通过（另 2 个为非测试辅助脚本）。
- V103 专项：V103StrictScopeAndTimelineTest.py 与 V103ToolTimelineJavaContractTest.py 均通过。
- Android Java：AgentSessionDrawer 经过平台 stub 的 Java 编译合同检查；AgentToolTimelineRow 经过 Java 编译及模拟运行检查；四个被修改的 Java UI 文件通过语法解析。
- 播放链锁：tests/PlaybackChainLockTest.py 通过；播放/Agent Runtime 与 V101 源码保持一致。
- 敏感参数：API Key、访问令牌等工具调用 JSON 键值在时间线展示中遮盖；展示的是实际工具事件预览，不是模型私有思维链。

无法在当前环境中完成完整 Android SDK 构建、真机安装/动效验收，不能视为已通过这些验证。
