# Lunaxy Music V112 · 私人电台播放空间

## 本轮修改范围

基于 V111 正式源码，修改 `app/src/main/java/com/xingyu/music/ui/PrivateRadioDeckView.java`、`app/src/main/java/com/xingyu/music/MainActivity.java`、`app/build.gradle.kts`。没有改动任何 Agent 文件、音乐播放服务、每日推荐、私人电台候选推荐引擎或本地数据格式。

## 页面与交互

- 独立全屏星空播放空间；隐藏原 Mini Player 和 Tab（沿用 V111）。
- 标题「私人电台」顶部居中，右上角为「第 N 首」，无日常预载提示。
- 上下手势切歌的纯矩形封面卡片栈；歌曲名称和歌手移到封面下方。
- 进度条前的收藏按钮独立右对齐，播放、暂停、上一首、下一首在底部严格三键水平居中。
- 封面图片经原有 ImageLoader 加载与取色；进度条以及大播放键同步封面色。
- 点击当前封面：复用 `ArtworkFlipView` 翻至歌词面；滚动歌词选择时间、点击歌词行定位播放；歌词高亮复用 `LyricLineView` 和 `LyricParser`。
- 歌词从原 `LyricCacheStore`、网易云、QQ 查询，并通过歌曲身份验证避免异步请求串卡；切到其他歌曲时不会错误 seek 到后台播放的另一首歌。

## 源码/数据保护

Stable applicationId: `com.xingyu.music`、`versionCode = 1122`、`versionName = 112-stable`。

Beta applicationId: `com.xingyu.music.beta1`、`versionCode = 1121`、`versionName = 112-beta`。

**正式数据保留条件**：在电脑上用与既有 Stable 完全相同的签名证书构建并直接覆盖安装，绝对不要卸载旧 Stable 或清除数据。正式版本的本地用户数据与已下载音乐位置均未在 V112 代码中修改，但安装前仍请备份并核对 APK 签名。

## 在电脑构建

- Android Studio，JDK 17，Android SDK 36，Android Gradle Plugin 9.2.1，Gradle 9.5.0。
- 原源码的 `gradlew` 工具缺少 `gradle/wrapper/gradle-wrapper.jar`，如使用命令行 `./gradlew`，请先在受信任的 Gradle 9.5 环境恢复 Wrapper；或用已经安装的 `gradle :app:assembleDebug`。
- 安装后先验收：三键居中、爱心、封面取色、上下切歌、前后卡片、歌词翻转、歌词点选/滑动、连续预载、Agent/每日推荐正常。

本轮仅完成源码检查，**未执行 Android SDK APK 编译或真机测试**。
