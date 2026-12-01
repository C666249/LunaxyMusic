# V96 — 编译修复与 Agent 工具增强

## 构建错误根因
V95 的 MainActivity 使用 JSONObject/JSONArray，但漏掉 org.json imports；V95 的 isolated javac 只检查新 Reader，不包含 MainActivity，因此 Android Studio 出现 12 个无法解析的类型错误。V96 将导入补齐，并保留原 Playback Chain Lock。

## 工具
- `search_by_lyric`: 网易/QQ已有歌词索引并行反查（不是网页搜索，也不是普通歌名搜索）；提供歌曲候选，版权可播性仍由原播放链确认。
- `find_similar_songs`: 基于真实 seed 的歌手曲库 + 个人新歌雷达混合候选；不虚构 BPM/音频相似度。
- `build_smart_queue`: 复用私人雷达新歌候选，过滤已在队列的歌曲；默认 preview，apply=true 才追加，受用户意图闸门保护。
- `audit_playlist`: 歌单只读重复/版本审计。
- `get_taste_memory` / `update_taste_preference`: 用户明确声明的曲风偏好与回避歌手，保存在各应用自己的私有 SharedPreferences；曲风偏好作为未指定 style 时推荐的默认值，回避歌手会过滤个人推荐、相似歌推荐以及智能队列候选，不影响手动搜歌和原播放链。
- `get_recent_actions` / `undo_last_music_action`: 只可撤销本会话10分钟内的队列添加；队列有变化或待删除的是当前播放曲目时拒绝，避免误操作。

## 冻结区
没有修改 PersonalizationStore.java / PlaybackService.java / 四源原生播放器协议。R5 原有请求循环、超时预算保持一致；只对新增副作用工具增加意图闸门，并给系统提示追加工具选择规则。

## 边界
本版未引入真正的 BPM/律动向量、服务端协同过滤、批量删除自动执行。网络歌词索引可能要求登陆/限流，未找到就返回空候选；相似歌曲是启发式近似召回，不声称声学相似。

## 验收
请优先用 Beta 在 Android Studio 执行 `:app:verifyPlaybackChainLock` 和 `:app:assembleDebug`。之后测试歌词片段找歌、以歌找歌、智能队列预览/提交、撤销以及重启保存的主动偏好。

## 聊天滚动规则（最终确认）
- 仅新用户消息追加时，下一次 UI 布局完成后滚动到底部一次（含语音/外部唤起）。
- 思考状态、工具进度、工具详情展开/收起、助手回复不发起任何自动滚动。
- 手指手动滑动与既有键盘悬浮控件保留不变。

## 构建说明
- V95 缺失的 MainActivity JSONObject/JSONArray imports 已补齐；Playback Chain Lock 仍然开启。
- 源码中新增了真实业务方法的 javac+行为测试；未配置 Android SDK/Gradle 的环境仍需 Android Studio 进行正式 compileDebugJavaWithJavac。
- 先装 Beta 验证，再决定是否升级 Stable；请勿卸载 Stable 清除既有数据。
