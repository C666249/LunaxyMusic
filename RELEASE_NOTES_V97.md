# V97 · Music Intelligence & Agent Sessions

## 基线与主干保护
从 V96 源码增量开发；`RecommendationEngine.java` 与其 QA 镜像逐字节保持 V96；保留 Playback Chain Lock 清单；`AgentRuntime` 仅新增受预算约束的会话恢复入口，从 `send` 开始的原有执行循环逐字节不变。`AgentToolRegistry / AgentEnvironment / AgentConfigStore` 不变。

## 用户功能
- 日推仍根据最近听歌与音乐画像，新增手动刷新按钮；刷新仅使日推当天缓存失效并重新调用 V96 原推荐器。
- 私人电台优先以收藏的具体歌曲为种子，检索 ListenBrainz Labs 的录音级协同相似记录，通过四源搜索核对歌名、歌手；无可靠关联时降级 V96 原推荐器。无收藏不伪装个性化电台。尊重历史、收藏、歌单及14天推荐曝光排除。刷新再次轮换收藏种子。
- Agent `find_similar_songs` 优先使用已核实的录音相似候选，失败时继续使用 V96 兼容实现。Agent 私人推荐同样访问收藏曲目电台。
- 两套本地独立的会话 SQLite 存储；只保存 user/assistant 正文；标题、搜索、重命名、删除、新建，重启恢复，切换时恢复最近 12 条及 7800 字符量级的短上下文，绝不注入其他会话或旧 Tool JSON，执行中禁止切换。
- 侧栏为新写的原生动画，左缘34dp右滑、打开后向左拖动、拖动一半反向、点标题与遮罩关闭、系统返回均支持。页面依然只有发送消息后自动滚底一次，模型思考和返回答案不滚动。
- LightweightAudioFeatures 是独立可选的 PCM16 声学分析小组件，没有复制 Essentia AGPL 代码；只有获得合法解码音频时才能分析。**四源在线播放不宣称有真实 BPM 或音频级相似度**。

## 测试、构建边界
PlayBack Chain Lock 必须通过，不允许关锁；测试脚本在 `tests/`。本环境无法取得 Android SDK/Gradle 9.5 分发包，因此 Android Studio 真正 `assembleDebug` 尚需用户构建；独立 JVM/静态检查不能等同 APK 编译成功。
