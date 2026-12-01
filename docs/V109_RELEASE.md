# LunaxyMusic V109 — 本地音乐操作无需重复授权

## 范围
- 唯一变更的正式 Java 文件：`app/src/main/java/com/xingyu/music/agent/AgentRuntime.java`。
- 保持 V108 的播放链、歌单 CRUD/队列工具实现、Agent UI、对话、流式 Markdown、HTTPS、持久化与权限机制不变。
- `sideEffectAllowed` 对本地音乐工具不再匹配固定中文关键词，工具调用将直接执行。
- `open_external_browser` 的外部打开网页授权边界仍保留。
- 模型指令明确：本地音乐编辑不需要再次请求确认；未经用户要求的删除不应主动执行。
- 工具本身对歌曲匹配、歌单和队列合法性校验仍生效；Android 系统权限仍由 Android 管理。

## 验证
- 真实 Java 方法单测：V109LocalMusicNoGateTest.py，30 项断言通过。
- V109RuntimePreservationTest.py：将授权判断及提示语替换回 V108 内容后，整个 Runtime 哈希与 V108 源码一致。
- 播放链、渠道隔离、Agent 工具集成和 UI 重点回归完成。
- Android SDK APK 构建与手机端实际请求尚未进行。

## 正式使用注意
Stable 包名继续为 `com.xingyu.music`，但覆盖安装必须仍使用与你设备当前版本一致的签名证书。更新前请备份数据，不要卸载旧 Stable。
