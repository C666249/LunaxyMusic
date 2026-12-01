# V139 — Global Wake Agent Card / 全局星光唤醒

基线：V138 独立 Beta/Stable。没有修改 V138 的 PersonalWakeListener 或 AgentSpeechRecognizer。

1. 允许「显示在其他应用上层」后，唤醒服务可展示真实 Android 系统级卡片（TYPE_APPLICATION_OVERLAY），无需抢占前台 Activity。
2. 麦克风交接：先终止并等待 V138 个人唤醒 AudioRecord 退出，再启动 V137 已验证的本地优先 AgentSpeechRecognizer。
3. Agent 聆听 / 实时文字 / 思考计时 / 实际工具调用时间线 / 结果持续显示在同一卡片；整张卡片实际测量高度严格不超过 1/3 屏，超出区域仅内部滚动。
4. 5 秒后渐隐（失败 6.5 秒），完成或关闭后恢复个人唤醒循环。点 × 取消本次录音及在途 Agent Future，利用令牌过滤迟到回调，并防止取消后开始新的工具调用。已经提交的实际操作无法保证回滚。
5. 复用 AgentRuntime 和 MainActivity 的现有 AgentEnvironment 工具能力；不会提供第二套无功能的假 Agent。后台 Activity 若已经被 Android 系统销毁，会明确提示打开 App 一次恢复宿主，不把不可用显示成执行成功。
6. 初次使用需要在 Agent 设置中手动打开「授权全局唤醒横幅」，这是 Android 系统特殊权限。未授权时只保留 V138 的通知/打开 Agent 兜底路径。

## Scope/Protection
生产文件：MainActivity.java；agent/AgentVoiceWakeService.java；agent/AgentRuntime.java；新增 agent/GlobalWakeCard.java；其余原有源码 SHA-256 不变。播放链、数据库、V138 离线模板录入、V137 语音转文字均不修改。

## Verification
静态回归 + Python 保护校验；未执行 Android SDK 全量构建、荣耀 Magic6 Pro 真机前后台权限与悬浮窗测试。必须先 Beta 验证。

7. V139 修正：完整外层卡片实施高度上限；仅把真实 Agent trace 事件添加到思考时间线；限制历史行数，防止长任务不断占用内存。
