# Lunaxy Stable V181 · 歌曲操作菜单统一

- [V181 说明](RELEASE_NOTES_V181.md) · 181-stable（1812），仅歌曲菜单 UI 改造，正式发布须通过候选测试。

# Lunaxy Stable V180 · 把刚推荐的歌加入歌单

- [V180 发布说明](RELEASE_NOTES_V180.md) · 180-stable（1802），沿用固定签名和 Stable 更新通道。
- [回归记录](dev-logs/V180-agent.md)覆盖推荐后直接选歌单、按名称写入、创建后添加和失败后改口。

# Lunaxy Stable V179 · 连续推荐与建单

- [V179 发布说明](RELEASE_NOTES_V179.md) · 179-stable（1792），沿用固定签名和 Stable 更新通道。
- [回归记录](dev-logs/V179-agent.md)覆盖「名叫推荐」、跨空结果的连续推荐及确认边界。

# Lunaxy Stable V178 · 推荐续办与选择卡片

- [V178 发布说明](RELEASE_NOTES_V178.md) · 178-stable（1782），延续 V177 Stable 的包名、签名、存储和更新渠道。
- [Agent 审核与验证](dev-logs/V178-agent.md)记录跨轮结果绑定、冲突处理、轻雾卡片和测试边界。

# Lunaxy Stable V177 · 夜窗玻璃

- [V177 发布说明](RELEASE_NOTES_V177.md) · 177-stable（1772）。新增一个可选材质，不改既有默认、播放逻辑或更新行为。
- [Android 16 调控室验收](https://github.com/C666249/LunaxyMusic/actions/runs/50763187478)通过暗亮与窄屏减动效场景，旧材质配置保留。

# Lunaxy Stable V176 · 原位收藏与播放模式笔画

- [V176 发布说明](RELEASE_NOTES_V176.md) · 176-stable（1762）。保留原有播放逻辑、包名、固定签名和更新流程。
- [Android 16 回归](https://github.com/C666249/LunaxyMusic/actions/runs/50759179938)：暗色、浅色、窄屏减少动态效果三组通过。

# Lunaxy Stable V175 · 播放详情浮层与清透提示

- [V175 发布说明](RELEASE_NOTES_V175.md) · 175-stable（1752）。沿用 V174 启动时静默检查更新、固定签名及播放逻辑。
- [Android 16 浮层回归](https://github.com/C666249/LunaxyMusic/actions/runs/50751012990)：验证菜单与播放列表、正常与减少动态效果的交互路径。

# Lunaxy Stable V174 · 启动时静默检查更新

- [V174 发布说明](RELEASE_NOTES_V174.md) · 174-stable（1742）。保留 V173 播放逻辑、菜单与固定签名。

# Lunaxy Stable V173 · 播放详情菜单

- [V173 发布说明](RELEASE_NOTES_V173.md) · 173-stable（1732）。只更新菜单样式，沿用 V172 播放逻辑和固定签名更新流程。
- [菜单 Android 16 验收](https://github.com/C666249/LunaxyMusic/actions/runs/50728432321) 三组通过。

# Lunaxy Stable V172 · 连续选歌、自动检查更新和轻雾玻璃

- [V172 发布说明](RELEASE_NOTES_V172.md) · 172-stable（1722）。保留正式签名和原有升级渠道。
- 后续发版请在对应的 RELEASE_NOTES_V版本号.md 中使用二级标题「本次更新」和短横线列表。发布脚本只将该小节的前 8 条、最多 1000 字写入应用内更新清单。

# Lunaxy Stable V171 · Agent 语义与轻雾玻璃

- [V171 说明](RELEASE_NOTES_V171.md) · 171-stable（1712）。口语查询待播、按真实歌名移动并继续设定时；工具以原生回读核验。Agent 与歌单导入交互采用同款轻雾玻璃。
- [真实 Agnes 安卓回归](https://github.com/C666249/LunaxyMusic/actions/runs/50586607556) 六项通过；不是实体手机验证。保留 V170 短链、包名、固定签名和 Stable 更新通道。

# Lunaxy Stable V170 · 网易云歌单短链接兼容

- [V170 发布说明](RELEASE_NOTES_V170.md) · 170-stable（1702），基于 V169 Stable `8dd2578d6560f8ca0a6c10637f4006bb7280a913`。
- 官方短链接先展开为真实歌单 ID，再沿用旧导入链；长链接不新增网络请求。保持所有播放锁、原包名、固定签名、Stable 更新渠道及用户数据。

# Lunaxy Stable V169 · 播放器共享转场

- [V169 发布说明](RELEASE_NOTES_V169.md) · 169-stable（1692）。Mini ↔ 详情在原有封面和胶囊之外，共享歌名、歌手和播放／暂停键。
- 原签名、更新渠道、播放与音源逻辑保持不变。

# Lunaxy Stable V168 · 同款玻璃与共享转场

- [V168 发布说明](RELEASE_NOTES_V168.md) · 168-stable（1682）。Mini 和播放详情共用一个实时玻璃进度胶囊，随播放器展开过渡。
- 仅修改 UI，保留 V167 播放/音源链、固定签名及更新渠道。

# Lunaxy Stable V167 · 播放进度胶囊

- [V167 发布说明](RELEASE_NOTES_V167.md) · 167-stable（1672）。复用 Mini 的播放状态胶囊到详情页；起播后渐隐留白。
- Mini 检索保留右侧定位，确认起播后居中显示；保留 V166 播放策略、固定签名与更新渠道。

# Lunaxy Stable V166 · 在线检索与录音核验

- [V166 发布说明](RELEASE_NOTES_V166.md) · 166-stable（1662）。从 V165 升级，保留 Mini 玻璃进度、Agent、原签名与更新入口。
- [50 首实测](https://github.com/C666249/LunaxyMusic/actions/runs/49436270114) 47/50。测试源码与 QA 62a3795 对齐，原 30 首 28/30，新增 20 首 19/20。保留严格原录音要求，不以多轮并集替代同轮得分。

# Lunaxy Stable V165 · Mini 右上方同款玻璃播放进度

- 基于 V164 Stable，保留固定签名、应用内更新和原有音源策略。
- 选源进度与 Mini 右侧齐平、间隔 10dp；共享 Mini 的玻璃配置。音频实际起播并前进才显示勾。
- [V165 发布说明](RELEASE_NOTES_V165.md)。30 首在线命中率实验继续留在独立 QA 分支。

# Lunaxy Stable V164 · 播放选源、回退与真实起播核验

- 基于 V163 Stable `afac3e2346f9de081cc03c3e2e9b78a328f032bf`，版本 `164-stable / 1642`。保留 `com.xingyu.music`、固定签名、Stable 清单、四线程下载、Agent、歌单和收藏数据。
- 只移植 [Android 16 真播放通过的 QA 播放链](https://github.com/C666249/LunaxyMusic/actions/runs/49325339763)：按同录音保留可核验候选、过期地址有界恢复、切歌取消和真实播放器回读。
- 同次冷启动累计 13/15、18/20 通过，两首无可核验音频，不保证其他设备或长期命中率。详见 [V164 发布说明](RELEASE_NOTES_V164.md) 和 [逐轮证据](docs/PLAYBACK_REGRESSION_2026-12-14.md)。

# Lunaxy Stable V163 · 组合请求的受约束模型提案

- 基于 V162 正式版 `12a89dc9b283ab8f74aebaa2c221769b33c6ec7a`，保留包名、原签名、播放核心和四线程更新链路。
- 选择任务允许模型解释自然语句，App 确认具体对象和结果。验收边界见 [V163 发布说明](RELEASE_NOTES_V163.md)。

# Lunaxy Stable V162 · Agent 连续执行、待播预览与推荐反馈

- 基于官方 V161 Stable `6e504a601fc61aca61d74af4c3469a3248106d2e`。保留原包名、签名、播放核心和四线程更新链路。
- 三项候选改动的范围和验收方式见 [V162 发布说明](RELEASE_NOTES_V162.md)。

# Lunaxy Stable V161 · 实际队列落点与推荐选歌

- 基线 V160 Stable `f1dfe1e5c1c71f89998d1e89b17a32fa0fb3259e`，版本 161-stable / 1612。保留原包名、固定签名、播放链路和 Stable 更新渠道。
- 参见 [V161 发布说明](RELEASE_NOTES_V161.md) 与 [真机反馈复现记录](dev-logs/V161-queue-and-playlist.md)。

# Lunaxy Stable V160 · 只读推荐与截断恢复

- 基线 V159 Stable `cef0a5d8050990be70535950cca2768e602d52e7`，目标 160-stable / 1602；保留包名、固定签名、更新及播放链路。
- 参见 [V160 发布说明](RELEASE_NOTES_V160.md) 与 [推荐及截断开发记录](dev-logs/V160-read-only-recommendation.md)。

# Lunaxy Stable V159 · 已有结果核验与持续执行

- 基线为 V158 Stable `800f009ba10bc958c785c8ee4a8d6209d952291d`，版本 159-stable / 1592，包名、固定签名、Stable 更新渠道与四线程下载不变。
- 按经真实工具核验的目标状态推进；主题歌单已存在时，可以保留原歌单并继续添加缺少的已选录音。参见 [Agent 目标](docs/LUNAXY_AGENT_GOAL.md)、[开发记录](dev-logs/V159-goal-loop.md) 和 [发布说明](RELEASE_NOTES_V159.md)。

# Lunaxy Stable V158 · 主题歌单可执行链路

- 基线为 V157 Stable `ab922b878065130eeabeb619a24c4839b1c3a56c`，目标 158-stable / 1582，包名、固定签名和应用内更新通道不变。
- 修复「创建歌单」依赖自身导致工具永远不可用的问题。主题型请求根据实际曲库展示候选，选曲后仅写入新建歌单，并重新读取检查歌曲和顺序。
- 手动命名的空歌单保留；重复标题不覆盖旧歌单；创建后添加失败时显示部分完成，不盲重试。
- 参见 [发布说明](RELEASE_NOTES_V158.md) 和 [开发记录](dev-logs/V158-playlist.md)。

# Lunaxy Stable V157 · 原生工具与可确认队列位置

- 基线为 V156 Stable `8560c17f4087c3146d3cb8880a1a8f6615f229f2`（1562），目标 157-stable / 1572。包名、固定签名、原更新渠道和四线程下载不变。
- 选曲后才发现待播队列不足时显示真实剩余待播数和可行的下一首或队尾，未经确认不替换原意，不改变当前播放。
- 详见 [发布说明](RELEASE_NOTES_V157.md) 和 [开发记录](dev-logs/V157-native-tools.md)。

# Lunaxy Stable V156 · 真实回执与持续执行

- 基线为 V155 Stable `8f8b09d36782d93d601f78f5cb5b447c92172b3f`（1552），目标 156-stable / 1562。原包名、签名及四线程更新机制保持不变。
- 测试覆盖两条真机原话、无工具的虚假完成、后续确认与回读。详见 [V156 发布说明](RELEASE_NOTES_V156.md) 和 [开发记录](dev-logs/V156-agent-stable.md)。

# Lunaxy Stable V155 · 同一任务内选择与继续

- 基线为 V154 Stable `702e17b755739fb0a2215694301a3c19e88eafec`（1542），目标 155-stable / 1552，包名、固定签名和应用内更新通道不变。
- 歌曲、歌单、队列位置选择绑定原任务和真实本地数据；提交时复核，必要时刷新选项。选择完成后继续已授权的任务，不重复已核验的写入。详见 [V155 发布说明](RELEASE_NOTES_V155.md)。

# Lunaxy Stable V154 · 队列落点与朦胧玻璃选择面板

- 基线为 V153 Stable `8f4cc8169abebb003bb444e54f78ae927412807c`（1532），目标 154-stable / 1542；原包名、签名和更新通道不变。
- V153 重现「接下来的第三首」排成下一首却仍返回成功。详见 [V154 发布说明](RELEASE_NOTES_V154.md)。

# Lunaxy Stable V153 · device-reported Agent hotfix

- Base is the verified V152 Stable source `b566a5fdb9c3a5c6517130f94c1d7eda8608d531` (1522); target 153-stable / 1532 with the same package, fixed Stable signer and update transport.
- V152's gesture treated a partial drag as a live page mount. A qualifying pull followed by finger divergence and release could retract it entirely. V153 removes drag-driven visual state and uses one committed top entry instead.
- V152 could route a queue ordinal to the catalog and mark “已收藏” complete without a Favorites tool. The V153 regression scope is actual queue evidence, verified selection and Favorites read/write, and no mutation-success receipt from model prose alone.
- Physical gesture, covering installation and real configured model response still require acceptance. See [release notes](RELEASE_NOTES_V153.md).

# Lunaxy Stable V152 candidate

- Stable source baseline: `3586d0df697a66366301dda91c5265b999a0dfd8` (1512); candidate package `com.xingyu.music`, version `152-stable` / `1522`.
- Actual tool events and typed task outcome drive the work trace. A denied out-of-scope call is not equivalent to a dispatched but unverified write; the lattice no longer reads model output prose to decide success.
- Four-lane updater and playback-chain files remain unchanged. Do not advertise over-install compatibility until CI verifies the prior signing certificate and the new Stable manifest.
- Integration, release, and handset acceptance are separate gates. Reproduction and acceptance steps are in [RELEASE_NOTES_V152.md](RELEASE_NOTES_V152.md); detailed development progress is in [dev-logs/V152-agent-stable.md](dev-logs/V152-agent-stable.md).

# Lunaxy Stable V151 candidate — Agent queue and native two-finger wake

Based on the verified Stable V1452 source (not an unverified local V150). Stable package and existing certificate pin retained; no playback-core modifications or data migration. Agent: 12 tool rounds / 40 calls; read/write intent and rejection corrections; batch insertion at relative upcoming slot or exact song reference; native two-finger down swipe in Activity; private task checkpoint with explicit restart only when no mutation dispatched, and no replay if a write was attempted; explicit local music notes with lexical retrieval; durable action receipts and conservative queue-add undo. No claim of full semantic embeddings, arbitrary task resume, or full playlist rollback. APK and device acceptance are gated by CI and manual tests.

# Lunaxy Stable V145 — resilient glass updater

- V144 Agent and original playback chain unchanged. Four validated HTTP Range lanes where supported, single-stream fallback otherwise, per-manifest SHA-keyed part files, bounded retries and low-throughput detection, private cache and whole-file SHA-256/package/version/certificate checks. The glass panel displays real lane bytes, measured throughput, remaining estimate and verification/install stages; detaching it no longer cancels transfer. Explicit pause and Activity destruction stop transfer, cache parts remain subject to OS eviction. Error details are visible with retry and persisted for the next update check; process termination can only be inferred from an unfinished record. No signing or manifest-channel changes. Local HTTP behavioral regression test added to release workflow; real GitHub/mobile network performance still needs device acceptance.

# Lunaxy Stable V144 — Agent evidence and native trace

- Based on Stable V143. Native function calling remains; bounded 5 tool rounds / 12 calls and one missing-action format repair. Strict UTF-8/JSON response and completion checks; mutation replies are derived from verified receipts, not model prose. Playback waits for target, connected state, no loading/error and increasing position. Timeout is unconfirmed; no automatic playback repeat. Main-thread bridge reports timeout/errors. Verified library/queue readback where available. Native trace semantic icons ported from Nexa 149; 12-spoke spinner. No new permissions, signing or playback-chain changes. Physical device validation pending.

> 当前版本：V132 Stable · V131 基础上仅修正暂停时 B 光幕继续流动，详见 RELEASE_NOTES_V132.md。

## V129 Stable · 2026-10-10
进度条灰色粗底框改为居中细线；仅收纳模式压缩 29dp 纵向跨度；全览位置不变。详见 RELEASE_NOTES_V129.md。

## V127 Stable · 2026-10-10
播放器进度/三键上移，中央白色实心呼吸星芒保留原有收藏变形；详见 RELEASE_NOTES_V127.md。

# Lunaxy Music — V122 Stable Current State

- Android Studio 完整独立源码工程；`versionCode=1222`，`versionName=122-stable`，`applicationId=com.xingyu.music`。
- V121 Stable 用户上传的原版源码升级；Stable/Beta 双轨各自保留渠道专属服务与身份。
- V122 主播放页使用五键对称级联，默认尖菱形，展开心形；底部三键 70/66/70dp 与白色跳歌图形；MingCute Regular Android VectorDrawable。详情见 `RELEASE_NOTES_V122.md`。
- Stable 本地数据库、SharedPreferences、历史数据、歌单、缓存格式与 `PlaybackService` 均未迁移或重置；覆盖安装需要原签名。
- QA 镜像 Java/图标资源更新。源码级静态锁已验证，**Android SDK 环境不可用，尚未实际构建 APK / 真机 UI 验收**。

---

## 以前的历史项目状态（以下标题属于旧版，不再是当前身份）

# Lunaxy Music Project State — V92.9.22 Agent Edition

## Identity

- Beta: `com.xingyu.music.beta1` · `92.9.22-beta69` · versionCode `1009`
- Java 17 · compileSdk 36 · minSdk 26 · targetSdk 36
- Stable 数据与升级链：**不迁移、不清空**

## Agent architecture

- `agent/AgentRuntime.java`: OpenAI-compatible multi-round tool-calling loop, default Agnes 3.0 Flash.
- `agent/AgentToolRegistry.java`: centralized tool schema + execution registry.
- `agent/AgentEnvironment.java`: narrow boundary between model/tool layer and Lunaxy runtime.
- `agent/AgentConfigStore.java`: provider/model/key/wake settings.
- `agent/AgentVoiceWakeService.java`: optional foreground wake-word bridge; it does not perform LLM reasoning.
- `ui/AgentPanel.java` + `ui/AgentOrbView.java`: native Agent surface and semantic phase animation.

## Tools

`get_recent_listens`, `get_taste_profile`, `get_personalized_recommendations`, `search_music_catalog`, `play_music`, `get_now_playing`, `playback_control`, `web_search`, `open_external_browser`.

Recommendations come from the real `RecommendationEngine / PersonalizationStore / PlaybackBehaviorTracker` data. Playable search fans out to 网易 / QQ / 酷我 / 酷狗 and merges canonical identities. Web search uses DuckDuckGo HTML with Bing RSS fallback.

## Safety / side effects

App-side guard blocks visible side-effect tools (`play_music`, `playback_control`, `open_external_browser`) unless the current user request explicitly asks for the corresponding action. This is enforced in addition to the system prompt.

## Voice migration

Legacy `voice/VoiceAssistantService`, `VoiceAssistantContract`, parser/search classes, `VoiceAssistantPanel`, `VoiceOrbView`, and `VoiceGlassDrawable` have been removed. Voice is now only an Agent input modality. The manifest registers `.agent.AgentVoiceWakeService` instead.

## Stability boundary

`PlaybackService`, source routing/resolution, offline/download, recommendation engine internals, library formats, and locked playback methods remain unchanged. `tests/playback-chain-lock.json` was updated only to remove locks for the deliberately deleted legacy Voice implementation; all remaining original locks pass.

## Validation

- Complete `tests/*.py`: PASS
- `tests/AgentArchitecturePolicyTest.py`: PASS
- `tests/PlaybackChainLockTest.py`: PASS
- Android Gradle build: NOT COMPLETED in this container because Gradle 9.5.0 first-download host `services.gradle.org` cannot be resolved.
## 2026-10-07 Agent 编译热修
- 修复 `AgentVoiceWakeService` 对未声明 `androidx.core.app.NotificationCompat` 的依赖，改用 minSdk 26 可直接使用的系统 `Notification.Builder`。
- Stable/Beta 同步修复；后续每轮继续按双源码交付合同同时输出 Stable + Beta。


## 2026-10-07 Agent R2 — Voice / Trace / Markdown

- 前台语音输入改为 `AgentSpeechRecognizer` 兼容链：系统 `zh-CN` → 无语言约束 → OEM `zh_CN` → on-device 最后兜底；不再强制离线，针对荣耀等 ROM 的 error 12/13。
- 后台唤醒新增 `ACTION_PAUSE/ACTION_RESUME` 麦克风交接，前台听写期间后台监听会真正释放录音资源。
- 新增 Operit 风格的个人离线唤醒：`PersonalWakeFeatureExtractor` + `PersonalWakeListener`，AudioRecord/MFCC/DTW，设置中训练 3 次“露娜希”后优先使用，不依赖系统中文 STT 包。
- 新增 `AgentTraceCard`：理解、规划、工具决策、参数、执行结果、整理答案全部可点击展开。展示可审计执行摘要，不暴露模型私有逐 token chain-of-thought。
- 新增 `MarkdownRenderer`：最终 Agent 回复以原生富文本呈现，不再裸显 `**`/列表/代码标记。
- Python 回归现为 27 个文件全部通过；Agent architecture 31 项、voice/trace/Markdown 15 项专项检查通过。


## 2026-10-07 Agent R3 — recognizer lifecycle compile fix

- 修复 `MainActivity.onDestroy()` 调用 `destroyAgentRecognizer()` 但方法缺失导致的 `compileDebugJavaWithJavac` 失败。
- 新实现先递增 `agentVoiceGeneration`，阻止 Activity 销毁后 260ms 延迟回调继续创建识别器。
- 随后复用 `cancelAgentSpeechSession(true)` 释放当前 `AgentSpeechRecognizer`，并在需要时恢复后台唤醒服务的麦克风所有权。
- Stable/Beta 双源码同步修复，播放链不变。
- 全量 Python 回归 27/27 PASS；Agent architecture 31/31；voice/trace/Markdown 15/15。


## Agent R4 (2026-10-07)
Compact result-first UI; hidden tool/plan trace; Agent-specific 24s read timeout; max two tool rounds; no-tools finalizer; successful-tool fallback on Agnes timeout.


## Agent R5 (2026-10-07)

- One expandable observable execution card per turn; real tool arguments/results are visible without requesting hidden chain-of-thought or adding LLM calls.
- Tool registry expanded with saved-playlist CRUD/content ordering plus playback queue read/add/edit and direct saved-playlist playback.
- Search/recommendation/playlist/queue results carry bounded session `song_ref` handles used by write tools.
- Side-effect intent gates expanded to all new mutation/play tools.
- R4 timeout controls remain: max 2 tool rounds, 24s main request, 20s finalizer, bounded history/tool results and timeout fallback.
- 29 Python regressions PASS; Java parse check 0 syntax errors; playback-chain lock PASS.

## Agent R8 (2026-10-07)

- Baseline reset to R5; R5 AgentRuntime/ToolRegistry/Environment/ConfigStore are byte-for-byte frozen.
- UI-only work: center Agent nav entry, source-anchored spring open/close, iOS-style AgentPanel, supplied LatticeLoader native port.
- Back hierarchy fixed: Agent settings modal -> Agent chat -> underlying app.
- Operit review was used for architecture comparison only; no Operit executor/protocol/permission scheduler was inserted into the R5 tool chain.
- 30 Python regressions PASS on Stable and Beta; R5 toolchain hash-lock regression PASS.


## Agent R11
R11 keeps the R5 Agent calling core frozen, fixes direct-play song title taps, removes forced blue link styling, and ports FMV-DISCLOSURE-TODO-001 + FMV-DISCLOSURE-CASCADE-001 for the Agent execution disclosure. See `RELEASE_NOTES_AGENT_R11.md`.


### Music Intelligence 3.0 / R13
本版只对推荐引擎及既有 Agent 推荐接口作受控升级：以未听过的新歌为硬约束、四平台候选、曲风证据、跨平台排重；保留 R11-Hotfix2 消除 Agent 自动滚动的修复，详见 `RELEASE_NOTES_MUSIC_INTELLIGENCE_R13.md`。


### R14 Music Intelligence 3.1（当前）
保留 R13 新歌发现核心与 R11-Hotfix2 无自动滚动；新增本地歌曲级听歌行为分析、真实常听排行和 Agent 只读画像洞察；无数据库迁移、无播放链修改、无新歌词/相似搜索工具。
