# Lunaxy Agent 编译修复

本轮修复 Android Studio `:app:compileDebugJavaWithJavac` 中 `AgentVoiceWakeService.java` 的 4 个编译错误。

## 原因

`AgentVoiceWakeService` 使用了 `androidx.core.app.NotificationCompat`，但当前工程没有声明 AndroidX Core 依赖，因此 `NotificationCompat.Builder / CATEGORY_SERVICE / PRIORITY_LOW` 无法解析。

## 修复

- 移除 `androidx.core.app.NotificationCompat` import。
- 因项目 `minSdk = 26`，直接改用 Android 平台原生 `Notification.Builder(Context, channelId)`。
- `CATEGORY_SERVICE` / `PRIORITY_LOW` 分别改用 `Notification.CATEGORY_SERVICE` / `Notification.PRIORITY_LOW`。
- 不增加额外 AndroidX Core 依赖，避免仅为一条前台通知扩大依赖面。
- 增加 Agent 架构回归项，禁止该服务再次引入未声明的 `NotificationCompat`。

Stable 与 Beta 业务逻辑保持同源，仅渠道身份不同。
