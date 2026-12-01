# RELEASE NOTES — Lunaxy Music V92.9.18

## 展开入口：完整 90° 状态旋转

- 首页右上角工具 Hub 不再只侧偏约 10°：玻璃载体保持稳定，内部 4 点 glyph 在展开过程中完整旋转 90°；收起沿同一路径反向归零。
- 推荐区设置 Hub 使用同一规则，横向展开时反向旋转 90°，保持统一的“入口 → 展开状态”语义。
- 旋转仍由原来的单一可逆 progress 驱动，不新增独立 Animator；末端只有约 1–2° 的短暂惯性过冲，快速反点会从当前角度立即反向，不排队。

## 播放列表：入口旋转 + 底部生长 Sheet

- Mini Player 和 Full Player 的播放列表入口增加明显的 90° 角向冲量，随后用原有 PRESS spring 回正。
- 播放列表弹层不再仅从底部轻移 30dp 后淡入，而是以底边为视觉原点：先以更低的纵向尺度和位移出现，再向上“长出”，最后通过 `LAND` spring 轻微过冲并停稳。
- 该更强的 bottom-origin grow 只用于播放列表 Sheet；其他 Fraction Modal 保持原有 SOFT 动画，避免无意义地扩大动效。
- Reduced Motion 下跳过强烈生长幅度，保留短状态过渡。

## 稳定性边界

- 未修改 `PlaybackService`、音源解析、播放 URL、下载、Library 数据结构与迁移。
- 播放列表点击仍立即执行原有 `showPlaybackQueue()` 业务路径；本轮只改变 presentation。
- Stable 与 Beta 运行时业务 Java 保持同源；Beta 仅改变包身份、显示名、β 图标和版本元数据。
