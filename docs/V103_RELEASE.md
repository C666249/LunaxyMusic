# Lunaxy Music V103 Stable 源码交付

## 基线与改动边界

严格从 V101 Beta 的音乐、Agent 与视觉功能实现出发，未引入 V102 的 Agent 主背景变更、聊天自动滚动变更。

只修改：
1. 历史侧栏：缩短右滑完成阈值至原距离约一半；点击遮罩后从当前可视位置柔和收起，不回弹。
2. Agent 工具处理可视化：真实工具调用开始时逐行显示名称与运行中状态；完成时显示成功/失败及耗时；每行独立点击，箭头旋转 180°、详情逐级展开/折叠，展示工具名称、净化后的调用参数与返回结果预览。不是模型私有思维链。

V101 Agent 主背景 `AgentFogBackdrop.java` 保持字节级不变。

## 渠道及本地数据

- Beta: `com.xingyu.music.beta1`，versionName `103-beta`，versionCode 1031。
- Stable: `com.xingyu.music`，versionName `103-stable`，versionCode 1032。
- Stable 已同步 V101 Beta Agent 功能栈；恢复正式 Stable 的应用标识、名称、图标和系统服务事件前缀。
- Stable 覆盖升级时需要与手机上旧 APK **相同签名证书**；源码本身无法保证保留旧数据，切勿卸载旧版或用不同签名强制重装。

## 验证

源码级回归与 Java 语法检查、版本隔离、V101 主背景一致性、播放链校验。
不把该等检查当成完整 Android SDK 构建或真机通过。
