# Lunaxy Music V128 (Stable) — 封面取色流动进度条

**基线**：V127 Stable，原渠道 applicationId 不变。

## 改动

- 直接共享播放列表当前曲目 `FluidTrackHaloDrawable.coverSweepColors()` 的封面邻近色谱。
- `FluidSeekProgressDrawable` 通过 `PlaybackHighlightState` 的播放相位（43 秒周期）实现渐变流动；暂停、Reduced Motion 时冻结。
- 已播放区由原生 `SeekBar` progress level (`0..10000`) 精确裁切，流动色带随已播放长度缩放；未播放轨道仍为低对比度。
- 沿用原生拇指（封面单色），拖动、定位、歌词、跳播、全览／收纳布局均未更改。
- 播放器隐藏后停止帧调度；颜色随异步封面取色渐进切换。
- 保护双渠道、播放链、V122~V127 动效行为。

## 验证边界

已包含 `tests/V128FlowingSeekTest.py` 并加入 GitHub Actions；源码静态/结构测试不等于 Android 编译或真机帧率验收。
