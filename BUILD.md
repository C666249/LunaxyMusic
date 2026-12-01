> 当前版本：V132 Stable · V131 基础上仅修正暂停时 B 光幕继续流动，详见 RELEASE_NOTES_V132.md。

# Lunaxy Music V126 · Stable 编译说明

- 当前完整源码版本：**129-stable**；`versionCode = 1292`。
- 应用 ID：`com.xingyu.music`。
- Android Java 17、compileSdk 36、AGP 9.2.1、Gradle 9.5.0。
- 本地构建：Android Studio 打开项目；或在已安装 Gradle 9.5.0 且配置 Android SDK 的终端执行 `gradle :app:assembleDebug`。
- GitHub Actions：`.github/workflows/build-agent-apk.yml`，需要先将本源码放入 GitHub 仓库，而不是运行仓库里旧的 V92 工作流。
- 构建会检查 61 项播放链 SHA256 锁，并验证版本号与 APK 导出名称。
- `gradle/wrapper/gradle-wrapper.jar` 未随此源码提供，`./gradlew` 可能无法独立启动；可以使用已安装的 Gradle 或重新生成 Wrapper。
- **Stable 必须使用旧版相同的签名密钥，才能原地升级并保留手机里的收藏/歌单/下载与历史数据；此 ZIP 不含用户密钥。**
- V126 完成原播放链锁与定点静态合同检查；当前容器未配置 Android SDK 与 Gradle 完整环境，**尚未验证真实 Android 构建，未生成 APK**；以 `APK_BUILD_STATUS.txt` 为准。
