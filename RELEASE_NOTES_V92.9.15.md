# RELEASE NOTES — Lunaxy Music V92.9.15 Stable

## Cold-start Starfield Continuity

- 冷启动不再把数据层、缓存层、推荐/搜索 Store 和 PlaybackService 绑定工作堆在 Activity 第一帧之前。V92.9.15 先提交真实的 Lunaxy 星空 + App 图标第一帧，再跨两个 animation frame 延后运行时初始化，Android 12+ 的强制系统 Splash 因此只承担极短的系统交接。
- Android 12+ framework Splash exit 从 220ms 缩短为约 110ms；系统 Splash 结束后接住的是同一中心位置的 App-owned 图标，背后已经是首页真实 `StarfieldView`，而不是另一张纯黑静态启动页。
- 启动星空从较快前进速度平滑回落到首页常速，启动与首页共用同一个 Starfield 实例，不在交接点重建或刷新背景。

## Logo → Home growth choreography

- 首页数据准备完成后，不再对整个 `safeLayer` 做一块式淡入/上移。标题、歌词副标题、搜索框、最近播放、推荐区、最近导入、Mini Player、Bottom Nav 会先以透明/轻缩放状态就位，再以受控 stagger 逐组生长到真实尺寸。
- App 图标与首页生长有短暂重叠：图标以约 590ms 的柔和 fade/scale 慢慢隐去，同时首页各区从约 92% 尺寸生长到 100%，避免“Logo 消失 → 页面刷新一下 → 首页突然出现”的断层。
- stagger 总跨度有上限，长页面不会因为元素多而被机械串行；Reduced Motion 下直接落到最终状态，不保留大尺度位移/持续动画。

## Startup ordering

- Voice launch intent、自动聆听和首轮 onboarding 统一等到启动场景真正完成后再接管，避免在 Logo 尚未淡出时抢占首页。
- 大型 Library JSON 仍在 IO executor 解码；本版本没有修改播放、搜索、推荐、下载、LibraryStore schema、Voice 数据或缓存格式。

## Compatibility

No data migration. Stable applicationId remains `com.xingyu.music`. Existing library/preferences/download/cache/Voice data formats and the Stable signing/upgrade chain remain unchanged.
