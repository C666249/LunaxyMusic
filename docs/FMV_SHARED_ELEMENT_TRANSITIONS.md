# Lunaxy × FMV 共享元素转场

以下原生动效固定参考 Lab 10 的实现。可以按 FMV 编号或直接按 Lunaxy 中的场景名调用。 [FMV 共享元素转场总入口](https://github.com/C666249/FMV/blob/main/skills/fluid-motion-vault/references/motion/shared-element-continuity.md)

<a id="lunaxy-player"></a>
## 迷你播放器 ↔ 播放详情

调用「Lunaxy 的迷你播放器到播放详情的转场框」或 `FMV-HERO-PLAYER-LANDING-001`。框的几何和材质绘制分开，返回时框先准确缩回，再在落点交接给真实播放条。 [FMV 规则与参数](https://github.com/C666249/FMV/blob/main/skills/fluid-motion-vault/references/motion/lunaxy-player-landing.md) · [Lab 10 原版源码](https://github.com/C666249/LunaxyMusic/blob/59a890016ade0348badd1784901f8753854cfede/app/src/main/java/com/xingyu/music/MainActivity.java#L15383)

<a id="lunaxy-playlist"></a>
## 歌单卡片 ↔ 歌单详情

调用「Lunaxy 歌单到歌单详情」或 `FMV-HERO-PLAYLIST-001`。卡片、封面、标题和副标题一起过渡，返回时恢复列表滚动位置并定位同一歌单。 [FMV 规则与参数](https://github.com/C666249/FMV/blob/main/skills/fluid-motion-vault/references/motion/lunaxy-playlist-hero.md) · [Lab 10 原版源码](https://github.com/C666249/LunaxyMusic/blob/59a890016ade0348badd1784901f8753854cfede/app/src/main/java/com/xingyu/music/MainActivity.java#L4486)

## 同族网页案例

「签到网页展开收起数据飞」对应 WorkBuddy v5.2。数据在同页列表和详情之间飞行，切换账号时旧项收起与新项展开同帧开始。 [工作签到案例与演示](https://github.com/C666249/FMV/blob/main/design/web/cases/workbuddy-checkin-v5.md)
