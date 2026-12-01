# Lunaxy Music V99 Beta — 最终源码交付说明

## 本轮实际落地

1. **Agent 歌单写入闭环**
   - `add_songs_to_playlist` 在原有 `song_refs` 之外，支持 `song_queries`：`["林俊杰 - 冻结", "郑润泽 - 如果呢"]`。
   - 一次执行：定位既有本地歌单 → 并发搜索歌曲目录（最多两项同时） → 逐首严格核对歌名和歌手 → **全部核对完毕后**批量写入 → 再次读取目标歌单验证。
   - 任何一首查不到准确匹配或搜索超时：整批不写入。不能保证第三方曲库始终有数据，不使用不靠谱的翻唱/Live 版本凑数。
   - 遇到重复歌时报告 `already_present_count`，真实新增报告 `added_count`；不再仅依赖模型的文本承诺。
   - 单次最多 12 个 `song_queries`，总搜索预算约 15.5 秒，不等待无限时长；若已有有效 `song_refs` 则无需再次联网查询。
2. **短确认词处理修复**
   - 修掉 V98.2 递归错误、补全结果没有传给 Runtime 的漏洞。
   - **只有紧邻的上一条 assistant 明确请求“加入歌单”确认**时，“确认/加吧/好的”等才扩展为带目标约束的显式请求，进入保留的既有副作用安全门；删除等其它副作用不能由该逻辑升级授权。
   - 用户可见/本地历史保存的还是用户输入原文，内部仅用于构造当轮执行请求。
3. **UI 与手势**
   - 历史侧栏顶部 `LUNAXY / LIBRARY`、搜索、细分割线；无卡片的时间倒序单行会话、右侧 `⋯` 编辑菜单。
   - 顶蓝底紫柔光背景，右下角渐变 `＋`，旋转 90° 后开始新会话；任务正在进行时仍不允许切换。
   - 从屏幕左 1/3 横向向右滑动唤起，打开后可反向收回；关闭态不再把左滑当成展开操作。
   - 聊天正文裁切在固定头部/底部编辑栏之外，避免文字被浮动控件覆盖。
4. **保留的 V98.1 能力**
   - 私人电台默认保持已生成结果，只有主动刷新才联网再算；独立缓存持久化，刷新失败仍保留上次结果。
   - 原音乐源、播放路由、Agent Runtime 的受保护执行循环与个人化数据库结构不变。

## 构建/渠道/本地数据

- Android Studio 打开 ZIP 内的工程目录：含 `settings.gradle.kts`、`gradlew`。
- **Beta** `applicationId=com.xingyu.music.beta1` / `versionName=99-beta` / `versionCode=1017`。
- `compileSdk=36`、`minSdk=26`、Java 17。Android Studio 正常联网解析依赖后执行 `:app:assembleDebug`。
- Beta 与 Stable 包名不同，本地数据库隔离；**并不迁移或读取 Stable 私有数据**。
- 从旧版本覆盖安装需要一致签名。源码包**不含私有签名密钥**；GitHub Actions/Android Studio 默认 debug 证书可能与手机上旧 APK 不一致。
- 本地没有 Android SDK，未完成完整 Android Gradle APK 构建和真机验收。不能把 `javac` 桩测试当成 APK 构建成功。

## 测试结果（基于源码与 JVM）

- Beta：**44/44** Python 源码回归脚本通过（不含非测试的 `prepare-animation-validation.py` 与辅助模块）。
- `AgentSessionDrawer.java` Android UI 接口桩编译：通过。
- Agent 工具集成测试：旧 10 项与新增 6 项歌单/匹配断言通过。
- 单独确认词/歌名歌手匹配：9 项断言通过。
- 主体 AgentRuntime、AgentConfigStore 与冻结的播放链哈希均通过；旧工具整体哈希在“仅回退被允许升级的 `add_songs_to_playlist`”后与 V98.2 原基线完全一致。
- 对受改动的 Java 源进行 parse-only 语法检查：通过（不等于 Android SDK 编译）。

## 验收建议

首次只安装 Beta：先让 Agent 把“林俊杰《冻结》、郑润泽《如果呢》加入「网易+QQ」歌单”，检查搜索结果的真实歌手、写入数与歌单实际内容；再试“确认/加吧”续接、侧栏左侧 1/3 手势、下方菜单与电台缓存。验证无误后再决定是否动 Stable。
