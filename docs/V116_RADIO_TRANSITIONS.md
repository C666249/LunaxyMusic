# Lunaxy Music V116 · 私人电台切换动画

## 基线与保护

- 以 V115 Stable 为基线，私人电台之外的正式 Java 文件保持字节不变。
- Agent Runtime、网络调用、播放服务、下载与数据库以及推荐引擎未修改。
- 稳定版 package ID: `com.xingyu.music`；测试版: `com.xingyu.music.beta1`。
- Stable 升级请保留原签名，不要卸载旧应用以免丢失本地收藏与听歌记录。

## 交互改动

- 切换器是私人电台播放页进度条上方左侧的图标，和右侧心形收藏控件同尺寸、同高度、同水平边距：图标 26dp、容器 44dp、行 43dp，页面内边距 20dp。
- 发现队列页没有新增切换入口，保留右上歌曲数量。
- 点击切换器，使用现有 SpringMotion 动画语言从底部弹出私人电台专用选项面板。
- 可以在“前景翻开”（V115）与“双面立方体”（V113 透视代码复用，消除中途前后层切换）之间切换。
- 设置仅写入本应用私有 SharedPreferences(`private_radio_visual_preferences`)，无需数据库迁移；下次进入记住选择。
- 系统返回时优先关闭动画选项面板，随后维持原私人电台返回顺序。

## APK 版本与导出

- `versionName`: `116-stable`。
- `versionCode`: `1162`。
- `assembleDebug/Release` 自定义导出文件名已由 V113 / V111 改为 V116。
- Android Studio 原始 `app-debug.apk` 仍由 AGP 正常维护，同时导出带 V116 名称的副本。

## 验证范围

- Java 语法解析完成；V110、V112、V113、V114、V115 与 V116 私人电台专项源码检查通过。
- 61 项受保护播放链哈希检查通过。
- 正式 Android SDK APK 构建与设备手势验收尚未进行。
