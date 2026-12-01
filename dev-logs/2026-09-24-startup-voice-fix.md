# 2026-09-24 启动连续性、歌单转场、Voice 修复

## 范围和基线

输入：用户提供的 V92.9.15 Stable 源码 ZIP，未覆盖原 ZIP。参考视频显示歌单转场重影；冷启动问题根据用户反馈和独立运行验证定位。

生产 Java 仅修改 MainActivity.java、voice/VoiceAssistantService.java。额外修改 app/build.gradle.kts 加入播放链校验。保留 applicationId=com.xingyu.music、versionName=92.9.15、versionCode=995。

## 定位与处理

1. 启动存在最短展示时长、多条动画时间线、整库加载后建首页及首次播放回调重新 renderTab。改为后台准备存储、首页提前挂载、局部资料补入、单个渐变时间线、首次连接禁止整页刷新。歌词缓存磁盘读取移出主线程。
2. 歌单旧根视图在转场末段仍保留 12% 不透明度，造成旧歌单重影。点击时先隐藏源卡片之外的兄弟视图，代理接管时隐藏整个旧根视图，并在取消/返回/尺寸失败路径恢复可见性。
3. Voice 无音频提示实际来自连接 watchdog，不能判定麦克风无输入；超时原会话未释放，RMS 在后台模式被忽略，buffer 回调未处理，连接时间也消耗 9 秒命令窗口。增加统一就绪入口、旧会话代次隔离、销毁后重试和候选轮换、准确提示及失败后手动重试入口。仅本地模式重连遵守原选择。

## 打包前验证

- 23 个 Python 源码回归套件全部通过（包括新 Voice、启动连续性、播放锁测试）。Voice 新测试修改前 5 项失败，修改后全部通过。
- JVM 动效检查 223 项通过。
- Gradle 隔离测试构建成功；preBuild 打印 `Playback chain LOCK verified: 68 original files/methods`。
- Android API 35 模拟器，独立包 com.xingyu.music.animationqa，避免触碰正式包数据。
- 常规模式 296 项 Android 断言通过；减少动态模式 17 项通过。涵盖小歌单 16 首、大歌单 799 首、往返、转场中返回、前后台恢复、尺寸测量失败恢复、共享卡片唯一所有者、源页面不可见及首页实例连续性。
- Voice 15 项 Android 回调故障注入检查通过：空 buffer 不算就绪、非空 buffer 就绪、后台 RMS 就绪、就绪时开始完整命令窗口、不无限延长窗口、忽略旧会话音频/错误、暂停不被旧回调唤起、超时销毁和停止循环、仅本地不切系统、诊断准确且未创建播放命令。
- 当前模拟器常规启动采样到 11 帧，首页对象始终相同、Logo alpha 单调递减、星空同实例。该次启动到渐变结束为 1740 ms；减少动态为 849 ms。这是模拟器单次观察，不是实际设备性能承诺，也不据此声称 60 fps。
- 已查看实际首页及共享卡片飞行截图，未见旧歌单底层重影。

## 限制及交付

按用户要求，以上检查在最终 Stable APK 打包之前执行；之后只记录产物和哈希，不重复安装测试。

最终本地 `:app:assembleDebug --offline --no-daemon` 成功（21 秒），播放锁 68 项通过。APK 为 9,528,356 字节；哈希与签名类型记录在 `APK_BUILD_STATUS.txt`。本次没有创建 Git commit。

本机生成 debug 签名 APK；原发布签名私钥未在源码中提供，覆盖安装要求签名一致。实际 OEM 中文识别服务、网络和真实麦克风仍需用户手机验收；没有通过模拟器宣称实机识别已可用。

参考 Android 官方接口约束：
- https://developer.android.com/reference/android/speech/SpeechRecognizer
- https://developer.android.com/reference/android/speech/RecognitionListener

本地证据保存在 qa/source-test-results.txt、qa/qa-build.log、qa/android-run.log、qa/android-reduced-run.log、qa/prepackage-device/。发布源码包只包含压缩后的验证文字与选定截图，不包含隔离测试工程及 Gradle 缓存。
