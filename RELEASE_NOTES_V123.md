# Lunaxy Music V123 · 私人电台卡片切歌连续性修复（Stable）

## 基线与范围

- 采用 V122 Stable 完整源码作为唯一修改基线，参照用户提供 V118 Beta 的 `PrivateRadioDeckView.java` 卡片动画实现。
- **确认 V118 和 V122 的 `go()` / `layoutCards()` 主要飞出算法一致**：故故障不是简单的动画参数丢失，而是该路径本身存在动画时序问题，重排后更容易被观察到。
- 本版仅修改私人电台 `PrivateRadioDeckView.java` 及其 QA 同步副本、测试、构建身份与说明。其他播放器页面、星空、封面样式、Agent、AudioProviderHub、SourceCoordinator、PlaybackService 和持久化存储均保持 V122 字节不变。

## 确定性的顿挫时序及改法

1. 旧 `go()` 首先调用 `layoutCards(animated)`，动画马上尝试把来卡往目标移动，随后又 `incoming.animate().cancel()` 并强制 `setAlpha(.82f) / setScale(.865f) / setTranslationY(±28dp)`，**断开原来已预加载卡片的姿态**。新路径 `promoteCardsDuringFlight` 直接从当前最后一帧动画到正面；无状态瞬移。
2. 旧抛飞时长为 `255–420ms`，来卡时长为 `460ms`，抛飞 `.withEndAction` 内的 `layoutCards(false)` 会在来卡尚未完成时取消并重置动画。现在出卡结束仅维持透明，**490ms 后统一整理**，保证来卡 455ms、后排 390ms 均能完成。
3. 旧手势提交即同步进行创建临近卡片、封面色采样和 `onPositionChanged -> playPickedSong`。现在正常命中预加载卡片时不再在释放手指那一刻创建补位卡；切歌回调及封面色更新延至飞行开始后 **220ms**，确保起飞动画首帧先绘制。真实播放逻辑没有改动。
4. 动画期间触摸卡片不会执行 `layoutCards(true)` 取消仍在上升的卡片；新的卡片操作需等当前飞行完成。
5. 连续点“上／下一首”时保留最后一次意图，在当前视觉过渡完成后衔接，避免飞行中的旧卡被强制拉回。上下／左右滑动的方向、原始速度推动距离、翻面歌词、滑动阈值和手势优先级全部保留。

## 构建与数据安全

- `applicationId = com.xingyu.music`；`versionCode = 1232`；`versionName = 123-stable`。
- QA Java 镜像同步，测试 `V123PrivateRadioContinuityTest.py`、`V122PlayerCascadeRegressionTest.py`、`PlaybackChainLockTest.py`。
- 未修改本地数据架构或 `SharedPreferences` key；Stable 需要使用原发布签名才可覆盖安装。
- 环境缺少 Android SDK 时只能运行静态源码测试，不能宣称 Android 构建/真机动画已经验证。
