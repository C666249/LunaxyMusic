# Lunaxy V95 · Playback Chain Lock 修复

- 基线：R14 Taste Analytics（含 Music Intelligence 3.0 + 3.1）。
- 问题：R14 将只读 listeningAnalytics 方法放进 PersonalizationStore.java，违反 Gradle verifyPlaybackChainLock 的整文件 SHA-256 锁定；虽然 Python 测试豁免了新增方法，Gradle 没有豁免。
- 解决：恢复 PersonalizationStore.java 原版字节；将查询移入 ListeningAnalyticsReader.java，以 SQLite OPEN_READONLY 打开原有数据库，数据库名/版本不变，不迁移、不写入。
- MainActivity 只将原有统计读取改为独立 Reader；保留原有分析输出、Agnes 工具 Schema、工具执行循环、播放器及推荐器。
- 修复 PlaybackChainLockTest 对单文件的特殊豁免，与真实 Gradle 锁规则保持一致。
- 版本命名：V95（Stable）/ V95 Beta；applicationId 仍分别是 com.xingyu.music / com.xingyu.music.beta1。
- 构建说明：建议先验证 `:app:verifyPlaybackChainLock`，再执行 `:app:assembleDebug`。
