# V122 源码级验证报告

## 已运行

- `python tests/V122PlayerCascadeRegressionTest.py` — Beta/Stable PASS：渠道身份、五键次序、折叠可逆进度、子按钮点击区域、五枚 MingCute 原版 VectorDrawable、加号和爱心动画调用、全部 Java QA 镜像、播放链主要源码锁。
- `python tests/PlaybackChainLockTest.py` — Beta/Stable PASS：原始受保护播放链 SHA-256 哈希逐项校验。
- `python tests/AgentArchitecturePolicyTest.py` — Beta/Stable PASS：各 45 项 Agent 架构约束未受 UI 变更影响。
- `PlayerCascadeDock.java`：用 Java 编译器配合最小 Android API 桩完成 Beta/Stable 语法和局部类型检查，均 PASS。
- `app/src/main/res/drawable/mc_*.xml`：逐份 XML 解析 PASS；`qa/android-project` 新增 Java 和 SVG 转换资源与主工程字节一致。
- `.github/workflows/build-agent-apk.yml`：已升级 V122 的渠道版本号、构建导出名称和 V122 新增合同测试。

## 未运行 / 限制

- 当前运行容器没有完整 Android SDK、Gradle 9.5.0 与 Gradle Wrapper JAR；因此**未完成 Android Studio/Gradle 编译、APK 安装或真机渲染验证**。
- 用户原始工程保留很多历史 `Vxx` 检测脚本，其中部分硬编码旧版身份或者旧播放器的五键位置；直接聚合全部历史脚本会产生预期的旧断言失败。V122 正式云端构建已切换为当前专项合同、播放链锁及 Agent 架构合同。
- 实测需检查不同荣耀/Android 屏幕宽度、系统 Reduce Motion、点击热区、收藏之后图标状态、连续切换播放模式、桌面歌词悬浮窗权限、底部歌词滚动与页面返回导航。

## Stable 数据身份

- Stable 包名仍为 `com.xingyu.music`，新版本码 `1222` 高于原 `1212`；签名仍须沿用用户原密钥。
- Beta 包名仍为 `com.xingyu.music.beta1`，新版本码 `1221` 高于原 `1211`。
- 未修改 `PlaybackService`、原数据库／SharedPreferences 结构、下载逻辑或在线音乐路由。
