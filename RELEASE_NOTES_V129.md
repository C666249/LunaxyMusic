# Lunaxy Music V129 · Stable

基线：对应的 V128 Stable 工程，未合并另一通道源码。

## 修复 1：细轨道而非灰色矩形
- 根因：V128 `LayerDrawable` 背景层是 `GradientDrawable`，随原生 `SeekBar` 的控件 bounds 延展绘制，导致未播放灰色区域显得粗大。
- 修复：新增 `ui/ThinSeekTrackDrawable.java`，无论 `SeekBar` 分配的高度是多少，均仅在中心绘制 2.4dp 左右的低透明度细线。
- 不触动 `FluidSeekProgressDrawable` 封面色谱与时间相位，也不重写滑动回调。

## 修复 2：仅收纳模式压缩纵向布局
- 收纳：功能区 58→48dp、顶部 5→0dp，SeekBar 38→28dp，时间行 22→18dp。三键所在行随正常 LinearLayout 排版上移合计约 29dp（像素折算会因设备密度取整变化）。
- 全览：以上四项还原 58dp、5dp、38dp、22dp，与 V128 保持一致。
- 三个播放键的大小、横向间距（全览2dp／收纳25dp）、播放 Morph 与触摸回调不变。
- `setNowPlayingControlsMode` 的相同模式早退之前先恢复对应布局，使首次打开也正确采用收纳密度。
- 级联按钮在收纳态使用 48dp 高的实际点击范围，不会只是缩小父容器裁掉子控件。

## 验证
- 新增 `tests/V129SeekTrackCompactDensityTest.py`，其他版本测试保留。
- GitHub Actions 继续从当前分支构建；无 Android SDK 的离线环境无法声称 APK 已编译或真机通过。
