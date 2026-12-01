# Lunaxy Music V132 · Stable｜仅让暂停中的 B Light Sweep 继续流动

- 基线：V131 Stable 原工程（非 V130）。
- **唯一功能变更**：主播放器 / 迷你播放器的 B 光幕在音乐暂停时继续沿左至右运行；光幕周期仍为 2071ms（已选定的 0.7×）。
- 渐变颜色、封面取色、原有播放列表动画时钟、原生进度与暂停定位全部不变；暂停后圆形进度拇指仍停在原位置。
- 迷你播放器仍是原来的 **2dp 细条**，不添加指示器。两套页面布局、大小、位置、粗细完全不变。
- App 隐藏/退后台/控件不可见，以及系统要求减少动态效果时，维持原有节流与停止刷新处理。
- 生产 Java 只修改三个绘制/刷新相关文件：`LightSweepPainter`、`FluidSeekProgressDrawable`、`LightSweepMiniProgressView`，QA 对应镜像同步。没有修改 MainActivity、播放服务、Agent、数据库或其他功能。
- 此为源码与代码级验证；未声称已完成 Android SDK APK 编译或真机验收。
