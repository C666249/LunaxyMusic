# Lunaxy Music V124 · 主播放页播放列表的返回层级修复（Stable）

## 问题

V123 主播放页中央菱形展开为五个操作后，点击右侧“播放列表”会先调用 `nowActionDock.collapse(true)` 再打开弹层。因此即使用户只关闭列表，背后的五操作也已经收起；系统返回键同样如此。这不是图标绘制问题，而是子弹层打开事件错误地修改了父操作栏状态。

## 最小修复

- 仅从**播放列表普通点击**事件中移除 `nowActionDock.collapse(true)`，保留 `showPlaybackQueue()`；不引入恢复时的二次展开或闪烁。
- 列表打开期间父操作栏在弹层后持续保持原展开态；点蒙层空白、下滑关闭、系统返回均通过现有 `hideModal()` 关闭列表。
- 第一次返回关闭列表；第二次返回由 `handleBackNavigation()` 收起五功能；第三次返回才关闭主播放详情页。
- 播放列表图标、长按唱片浏览、爱心收藏/粒子动画、加号旋转、播放模式、桌面歌词、V123 私人电台卡片物理动画、Agent 与播放链均保持原样。

## 安全与版本

- 只更改 `MainActivity.java` 中播放列表的点击回调及其 QA 镜像；其他 Java 实现不变。
- `applicationId = com.xingyu.music`，`versionCode = 1242`，`versionName = 124-stable`。
- 增加 `tests/V124PlayerQueueReturnTest.py`，并继续运行 V122、V123、播放链锁及 Agent 原有检查。
- 没有数据库/偏好迁移、存储结构或签名更换；Stable 需要原签名证书覆盖安装。
- 当前环境没有 Android SDK；静态回归通过不等于 APK 编译或手机交互已经实测。
