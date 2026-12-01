# R11-Hotfix2 · Agent 聊天区不再自动滚动

基线：**R11-Hotfix1**（不是 R12）。只修复 Agent 对话区在思考、工具执行、回答和键盘切换时被多次 `smoothScrollTo` 强制拖动的问题。

- 删除 `AgentPanel.scrollBottom()` 以及全部自动触发（消息添加、执行状态、工具结果、输入框获焦、IME 打开）；不再在发送或回答完成时自动跳到底。
- **用户手动滚动仍然有效**；点击歌名播放、Markdown、Lattice、Chevron/Cascade 和键盘浮动输入框保持原样。
- 同步更新 `qa/android-project` 对应镜像源码，增加 `tests/AgentNoAutoScrollRegressionTest.py`。
- R5 AgentRuntime / AgentToolRegistry / AgentEnvironment / AgentConfigStore 原始哈希保持不变。
- 本次未完成 Android Gradle 真机编译，需先在 Beta 安装验证。
