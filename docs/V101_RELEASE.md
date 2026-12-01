# Lunaxy Music V101 Beta | Agent UI Polish

## 实现

- **内联确认卡**：只有原有运行时返回特定的“当前用户意图不足”时显示，不能把网络/查歌/写入失败误当成授权；卡片支持取消和确认，初始等待本轮结果，结束后才开放确认，不会并发重跑。确认仅重发限定范围的中文指令。
- **越权防护**：明确区分加入、移除、播放队列操作，避免续执行指令携带英文工具名造成 `play` 意外命中；`V101AuthorizationRetryContractTest.py` 对真实安全门执行多项正反向 Java 验证。
- **消息长按操作菜单**：针对用户气泡弹出贴近消息的蓝紫玻璃浮层，包含“复制消息”、“修改并重发”；编辑仅回填至输入框，用户手动发送，不会自动调用工具。
- **侧栏动画**：列表逐行错峰显现，三点操作菜单相对点击位置展开，重命名/删除自定义弹层带透明度/尺度/位移动效；右下角渐变加号带按压回弹。关闭与侧滑仍按原手势规则。
- **保持稳定**：Beta packageId `com.xingyu.music.beta1`；主音乐播放解析链保护未动。与 QA 项目中的 MainActivity、AgentRuntime、AgentToolRegistry、AgentPanel、AgentSessionDrawer 均已对齐。

## 验证

- 源码回归 Python 测试：46/46 通过（含新交互生命周期与真实 Runtime 授权检查）
- AgentSessionDrawer Java 合同 javac 编译：通过
- 修改后的关键 Java 文件：Java 17 语法解析通过
- Android SDK/真机构建：**未运行**。本包为完整 Android Studio 源码，不是已验证 APK。

## 安装

`./gradlew :app:assembleDebug`；GitHub Actions 配置也已同步 V101 产物名称。Beta 与正式稳定版采用不同 packageId，可并存。
