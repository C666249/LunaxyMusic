# Lunaxy Music V127 · 播放器留白与星芒细化（Stable）

从 V126 Stable 原版独立增量升级；包名、播放服务、DB / 私人电台、Agent 源码不变。

- 主播放页 SeekBar 顶部间距由 12dp → 0dp（进度条整体上移 12dp）。
- 播放／暂停 + 上一首／下一首 三键区上间距 4dp → 0dp（三键共上移 16dp）；收纳 25dp / 全览 2dp 水平按钮间距保留原样。
- 外层内容底部 padding 6dp → 25dp（额外 19dp 呼吸空间，增加滚动内容底部缓冲）。
- 中央收纳触发器从 2dp 线描四凹菱形改为约 26dp 白色**实心星芒**，1900ms 柔和闪烁带淡光晕；减少动态效果或脱离屏幕时自动停动画。
- 展开仍从星芒连贯形变为带暖红色的爱心，在后半程交给原来的 V121 纤细收藏心形；没有替换既有收藏按钮和收藏／加号／播放模式／播放列表回调。
- 仅修改 `MainActivity.java` 与 `PlayerCascadeDock.java`，复制到 QA 工程镜像；不对私人电台原有物理卡片代码做改动。
- 附 `tests/V127PlayerBreathingStarTest.py` 静态合同，并保留 V122–V126 与 Agent 检查。

未在本环境执行 Android Gradle APK 编译或真机帧率测量。
