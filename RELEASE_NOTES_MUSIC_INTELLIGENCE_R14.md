# Lunaxy Music R14 · Music Intelligence 3.1 · Taste Analytics

## 基线 / 范围

- 以 R13 Music Intelligence 3.0 为唯一基线，不包含 R12 会话侧栏。
- 本次仅升级**歌曲级听歌行为分析与既有 Agent 只读 Tool 输出**；日推/私人雷达新歌硬过滤、四源搜索、播放链和 R11-Hotfix2 防自动滚动保持不变。
- Stable 与 Beta 保留各自 package/applicationId，不清空歌单、收藏、听歌历史和数据库。

## 新增歌曲级听歌分析

- 在原有 `xingyu_personalization_v2.db` 的 `interaction_event` 上追加**只读**分析，不改表、不升级 DB 版本。
- `ListeningAnalytics` 根据 `play_start / progress / complete / skip / replay` 统计 7 天或 30 天的热门歌曲、实际记录听歌时长、播放开始次数、听完、重播、跳过、上一同长度时间窗变化。
- 不将 `favorite_add / playlist_add` 误当“最近常听”；不会因为歌单里某首歌很多而谎称最近反复听。
- 同一歌曲跨音乐平台的不同 ID 通过标题+艺人归并，不把不同歌手的翻唱合并到原唱。
- 按行为综合排序，单次误点/马上跳过不构成强偏好证据。样本稀疏时返回 low 可信度；未知 BPM/律动必须标注未知。
- 仅给出用户主动命名的歌单与近期已听歌曲相交形成的弱曲风线索，并标明其**并非音频分类结果**。

## 对 Agnes 暴露方式（只读、向后兼容）

- `get_recent_listens` 保留 `mode=recent` 默认行为；新增 `mode=most_played,days=7|30` 作为常听排行（默认7天）。
- `get_taste_profile` 原有歌手/数据覆盖度输出保持，新增可选 days=7|30，返回 `listening_analysis` 内含 `top_tracks`, `artists`, `play_starts`, `listened_minutes`, `trend`, `evidence_level`, `genre_from_listened_playlists`。
- `AgentEnvironment` 仅增加默认只读 `agentListeningAnalysis`；MainActivity 接入真实行为库，不增加网络或 Agnes 模型调用轮数。
- `AgentRuntime`、`AgentConfigStore` 字节级冻结；Registry 旧工具尾段和 AgentEnvironment 旧接口尾段 SHA 固定检测；所有旧数据库写入代码字节保持不变。

## 可靠性边界

- 统计范围只覆盖本机实际记录到的播放行为，历史 `interaction_event` 按原策略最多保存约 12000 条，长时间跨度可能不完整；分析输出的 `raw_events_truncated` 指本次查询超限，**不能保证**涵盖更早已清理事件。
- `listened_minutes` 以应用已采集的进度增量为依据，不等同于设备系统级播放追踪。
- 没有真实音频 BPM、声学向量或强标签的数据不擅自推断律动或节奏，不把数据覆盖度说成推荐正确率。
- 本版没有改推荐模型权重，也没有新增歌词搜索/相似歌曲/智能队列 Tool；它们后续复用本版可靠数据层。

## 测试与交付

- `tests/MusicIntelligence31RegressionTest.py`（真实生产 Java 分析代码的行为测试，14 个断言）。
- `tests/JavaSourceSyntaxCheck.java` 用 JDK compiler API 解析变更 Java 的语法；这不等于 Android Gradle 编译。
- 原始旧工具、R5 模型循环、播放链分段冻结、R11-Hotfix2 不自动滚动回归。
- 完整 Gradle/API/真机集成需在 Android Studio 或云端构建后验证；本地没有可用 Android SDK/Gradle 依赖，不能声称 APK 构建已成功。

## 下一阶段规划（此版未实施）

`search_by_lyric` 歌词片段找歌、`find_similar_songs` 以歌找歌、智能队列、操作撤销、长期偏好、曲目级权威曲风标签与可信音频特征。
