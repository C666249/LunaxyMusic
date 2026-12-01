# V140 唤醒稳定性分析与排查

## 对照结论

- V138 和 V139 的离线唤醒 `PersonalWakeListener` 实现相同；V139 增加了后台麦克风交接、悬浮横幅与 Agent 转接。
- `麦克风监听中` 不意味着成功检测到一段唤醒词，更不意味着通过 MFCC/DTW 模板匹配。
- V139 的 `stopListeningSources()`、延迟 `startListening`、前后台音频交接混用时，可能出现上轮异步回调延迟影响新会话；V140 添加 `wakeEpoch` 保护。
- V140 **不**降低阈值、不重训模板、不替换 Vosk，不碰现有 V138 录入算法。修复生命周期竞态，建立必要的漏检诊断；真实唤醒召回率还需要真机测试。

## 借鉴 Bookkeeping / FlowLedger 的边界

Seamless Bookkeeping 原仓库： https://github.com/DykiSensei/seamless-bookkeeping
- 常驻 KeepAliveService 通过 startForeground / START_STICKY 降低系统杀进程概率。
- PaymentNotificationListenerService 依赖 Android 系统的 onNotificationPosted 事件回调。
- AccessibilityCaptureService 的事件处理、来源过滤与重复事件抑制，适合作为事件架构参考。
- 支付通知是系统推送的确定事件；唤醒词检测是音频采集 + VAD + MFCC/DTW 模型匹配，本质不同，通知代码不能提高语音识别本身的召回。

## 新版操作与解释

- 成功录音时：通知 `音频采样正常 · N 秒 / 峰值 X.XXX`，证明 AudioRecord 真有 PCM 帧；不保存声音。
- 有语音片段但没有匹配时：`检测到声音 · 匹配 0.xx / 阈值 0.yy · 未触发`。若音频长度不符，提示语速不匹配。
- 成功时：Logcat `LunaxyWake: PERSONAL_WAKE_MATCHED`，进入真实全局悬浮卡片。
- Agent 设置：`测试全局横幅显示 · 不占麦克风` 是单纯浮层 UI 自检，不会伪造唤醒成功、不会发送任何命令。
- 查看 Android 事件（有 adb 的情况下）：`adb logcat -s LunaxyWake:I`。不会打印原始音频或唤醒词内容。

## 真机验收

1. 更新 V140 Beta，不清除已保存的个人唤醒模板，检查原来的 3/3 是否保留。
2. 在 Agent 页面点击 `测试全局横幅显示`，验证绘制权限；这一步不会开始识别。
3. 锁屏解锁后在微信 / 桌面中测试唤醒 20 次，分开计数声音收到、候选匹配与实际成功次数。确认误唤醒是否增长。
4. 检查语音唤醒后是否自动打开全局横幅、完成指令语音识别、调用 Agent 后重新待命。
5. 如果通知保持音频采样正常但“你好”没有触发，可根据 `匹配 / 阈值` 读数决定下一版是否引入说话速度容差、噪声门限调整或 dedicated wake word 模型。

## 测试边界

通过纯 Java VAD 模拟、源文件保护哈希与 Java 语法解析。未完成 Android SDK APK 构建、HONOR Magic6 Pro 实机录音测试，因此不声明已解决所有漏检。
