# Lunaxy Music V122 — 播放详情页克制化 / 五键对称级联

## 基线与边界

- 分别基于用户提供的 `LunaxyMusic-V121-Beta-Source(1).zip` 与 `LunaxyMusic-V121-Stable-Source(1).zip` 实施；不跨渠道混用业务版本。
- 只改主播放详情页的图标表现、展开状态、三键控制间距与必要的 UI 支持类；不修改 `PlaybackService`、歌曲解析、收藏存储格式、歌单存储格式、Agent工具调用链、星空/唱片/歌词业务实现。
- Stable `applicationId = com.xingyu.music`，versionCode `1222`，versionName `122-stable`；Beta `applicationId = com.xingyu.music.beta1`，versionCode `1221`，versionName `122-beta`。两个渠道同机独立安装。

## 新交互

1. 详情页下部仅保留上一首／播放暂停／下一首。复用私人电台的 70dp 次控制／66dp 主控制／两侧各 25dp 间距；上一、下一设为白色。保留原 Play/Pause 可中断图形 Morph、主播放按钮封面色反馈和方向短动效。
2. 标题下方操作区默认只展示**四条凹曲边形成的尖菱形**（四尖星）。第一次点击使菱形四段贝塞尔曲线连续变成爱心轮廓，四个功能键以同一个可逆进度向两侧连锁展开。展开后从左到右：播放模式／桌面歌词／爱心／加号／播放列表。
3. 展开四键来源于 GitHub `MingCute Regular` 真正的 SVG 路径，转换为 Android VectorDrawable (`mc_repeat_one`, `mc_repeat`, `mc_shuffle`, `mc_miniplayer`, `mc_playlist`)；收藏爱心同样使用 MingCute 原版线条，但仍由原 `IconView` 负责填充和已收藏反馈。
4. **加号沿用原本 `IconView.Type.PLUS` 和 `animatePlayerAddTap` 90° 持续旋转**；**爱心沿用原 `setFavoriteState`、`animateHeartBurst`、弹簧按压与震动反馈**。无需修改 `LibraryStore` 或 `PlaybackService`。
5. 中间符号第一次点击展开、展开后点击可收藏／取消收藏；长按爱心或点操作栏空白处收起；展开未完成时快速再点可从当前动画帧反向收回。模式键可反复点击切换。歌词和队列操作展开既有入口，保留其原始功能。
6. 无障碍描述随入口展开状态变化；所有四个子控件为 48dp 触控区域，不以 SVG 视图本身承载点击。
7. 布局按当前播放器内容宽度计算按钮横向位移，不在展开时改变整个页面的纵向尺寸；Reduced Motion 下立即到达可用终态，避免等待。

## 代码位置

- `app/src/main/java/com/xingyu/music/MainActivity.java`: buildNowPlaying、mode vector 状态同步、系统 Back 收起与关闭重置。
- `app/src/main/java/com/xingyu/music/ui/PlayerCascadeDock.java`: 继承 `FluidToolDock` 的单 progress／错峰联动原理，新增双侧对称 5 宫展开和四尖星 ↔ 爱心几何 Morph。
- `app/src/main/java/com/xingyu/music/ui/IconView.java`: 仅播放器专用 heart 选择 MingCute 心形路径，保留全局其他心形渲染。
- `app/src/main/res/drawable/mc_*.xml`: 精确复用 MingCute Regular 的五个 SVG 路径，适配原生 Android tint。
- `qa/android-project/app/...`: 对应 Java、VectorDrawable 镜像。

## 开源素材许可

[MingCute Icons](https://github.com/mingcute-design/mingcute-icons) · **Apache License 2.0**。
原始路径分别为 `assets/svg/core/regular/media/{repeat_one,repeat,shuffle,playlist,miniplayer}.svg` 与 `assets/svg/core/regular/shapes/heart.svg`。保留来源归属和本工程原有许可证独立性；修改的是资源格式与播放器独立展示逻辑。

## 验证与限制

- 独立静态合同 `tests/V122PlayerCascadeRegressionTest.py`：检查双渠道身份、作用域、触控、路径、动画和 QA 镜像。
- `tests/PlaybackChainLockTest.py`：验证原工程锁定播放链哈希未漂移。
- 原始版本号硬编码的早期历史测试不应作为 V122 身份测试：不应把 V122 再写回历史 V105/V121 编译身份。
- 当前容器缺少 Android SDK / Gradle Wrapper JAR，**未能完成真实 Android 编译、设备渲染或 APK 安装测试**；首次在手机上验收时应重点检查窄屏适配、点击热区、双向展开、收藏后页面刷新和覆盖安装。
- Stable 原有收藏／歌单／历史数据格式均未改变。覆盖安装需使用用户原 Stable 签名密钥；调试签名不能替代正式签名。
