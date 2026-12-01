# RELEASE NOTES — Lunaxy Music V92.9.17

## 播放详情页 Play / Pause 连续形变

- 播放详情页底部主播放按钮不再表现为三角图标塌缩后再长出暂停条；Play 与 Pause 被建模为同一符号的两块连续几何。
- Play 状态的三角形从内部自然分离并迁移成左右 Pause 双条；反向切换沿同一路径合拢，整个过程中没有独立图标 crossfade。
- 快速连续点击会取消旧目标，从当前已绘制的 morph progress 立即反向；动画时长按剩余形变距离缩放，不排队、不重新跑完整时长。
- 新增 `SpringMotion.CONTROL_MORPH` 与 `controlMorphDuration()` 语义 motion token，保持高频状态切换单调、短促、无可见弹跳。
- Reduced Motion 继续保留短状态过渡，但明显压缩持续时间。
- 播放详情页主按钮补齐“播放 / 暂停”动态无障碍描述。

## 稳定性边界

- 未修改 `PlaybackService`、音源解析、播放 URL、下载、Library 数据结构与迁移。
- `playback-chain lock` 保持通过。
- Stable 与 Beta 运行时 Java 源码保持同源；Beta 仅改变包身份、显示名、β 图标和版本元数据。
