# Lunaxy Music V141 Stable

本项目是可在 Android Studio 打开的 V141 Stable 源码。应用 ID 为 com.xingyu.music，版本号为 1412，最低支持 Android 8.0。

1. 解压源码 ZIP，在 Android Studio 中打开顶层项目。选择 Android SDK 36 和 Java 17 或兼容的 Gradle JVM，同步依赖。
2. 用之前打包 V140 的电脑构建 debug APK。运行按钮或 Gradle 的 :app:assembleDebug 都会使用本机 Android Debug keystore。构建输出位于 app/build/outputs/apk/debug。
3. 安装在现有 V140 上时，选择系统的覆盖更新。原证书 SHA-256 是 57ad983bf70aec4d668d2a0e6f7ea850afd0f0724f021f926372bf27b28eeddb。签名核对可运行 SDK 的 apksigner verify --print-certs。

发布页同时提供已经用相同证书构建的 APK。未来从 Stable 分支构建并发布：不可变版本发布使用 lunaxy-stable-版本号，附件名使用 LunaxyMusic-Stable-版本号.apk；通过包名、版本、证书和 SHA-256 验证后，再更新 lunaxy-stable-channel 的 stable-update.json。请在原签名电脑上构建，密钥文件留在本机。

离线备份与跨版本迁移见 docs/PORTABLE_BACKUP.md。
