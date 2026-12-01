# Lunaxy Music V137 Stable — V133 + 语音输入，仅此一项

**基线**：V133 Stable 源码。Stable applicationId com.xingyu.music。与 V134–V136 不同，没有继承其其他模块。

## 唯一新功能：Agent 语音输入
- `AgentSpeechRecognizer` 回移 V136 已经得到用户实机确认的中文识别容错模式，默认先试 Vosk 中文离线识别、失败后 Android 系统识别。
- `OfflineAgentSpeech` 获取 16kHz AudioRecord PCM，模型随 APK 打包。首次装载解压，后续复用模型。
- `MainActivity` 的麦克风按钮控制、异步录音释放与语音识别结果转 Agent 对话；原有 Agent 模型、工具、播放器 UI 原样保留。
- 保持 V133 的语音唤醒实现原样，不移植 V136 的 Vosk 唤醒/个人训练更新。背景唤醒启用时仅沿用 V133 既有的暂停/恢复行为，并为输入交接留出缓冲时间。

## 不包含
- V134/V135/V136 音乐节奏、BPM、在线音频、音乐画像节奏队列、语音唤醒增强、语音诊断新页面。
- 不改变播放器、数据库、Agent 的权限与工具调用边界。Stable 与 Beta 互不共享 applicationId。

## 测试状态
- V137 语音输入定点保护及原有回归测试。若无 Android SDK，本地不能证明构建成功或手机麦克风工作；使用内附 Actions 工作流构建并在手机验收。
