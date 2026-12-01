# Lunaxy Music V113 — 私人电台「内视角立方体」

## 本版限制
从 V112 Beta / Stable 源码直接递进，只改私人电台 UI、该页面的系统返回分支、版本配置；并更新两个历史测试的版本白名单。没有修改 `AgentRuntime.java`、Agent 工具层、播放服务、收藏/歌单数据库、每日推荐或私人电台发现算法。

## 行为
- 当前封面点击翻到歌词面，歌词面左上角只保留单独的 `‹` 箭头（无「封面」二字）；点击或按系统返回先翻回封面。若正在翻转，延迟到动画完成后再返回。
- 从私人电台屏幕最左 1/3 区域右滑，页面由原始播放空间绕左侧转轴旋转 90°，旁边的推荐队列面跟随转入视角。关闭时反向旋转。使用 `SpringMotion.TAB_PAGE`，遵循 Reduced Motion 设置。
- 推荐队列显示最近最多 32 首已发现的实际歌曲、封面、歌手和当前选中项；点击歌曲调用原 `onPositionChanged()`，切换卡片与实际播放。下滑到列表底部按需请求下一批，列表顶部下拉超过约 74dp 也可主动补歌。
- 旧的 `onNeedMore()` 与 `PrivateRadioFeedV110.nextBatch()` 调用仍然是唯一推荐补充入口；并沿用原去重/播放引擎，**不伪造无限歌曲**。
- 系统返回层级：推荐队列（先关队列）→ 歌词反面（先回封面）→ 退出私人电台。

## 版本与身份
- Beta: `com.xingyu.music.beta1`, `versionCode=1131`, `versionName=113-beta`
- Stable: `com.xingyu.music`, `versionCode=1132`, `versionName=113-stable`
- 源码中不附任何生产签名证书。**Stable 必须继续使用已安装版本相同的签名证书来覆盖升级**。不要卸载旧 Stable 或清除数据/缓存。

## 验证边界
- Java 17: 真实 `PrivateRadioDeckView.java` 的 Android UI 依赖接口替身类型编译，Beta / Stable 通过。
- 151+ 条分支/锁定检查，历史关键回归和私人电台专项检查通过；仅改变 3 个正式构建文件。
- 本轮按用户要求 **没有使用 GitHub Actions，也没有完整 Android SDK APK 编译和真机验收**。
- 包中没有 `gradle/wrapper/gradle-wrapper.jar`；如电脑运行 `gradlew` 报找不到 Wrapper，请在可信 Gradle 安装下恢复 Wrapper JAR 或使用 Android Studio 配置的 Gradle 运行。
