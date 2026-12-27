# Lunaxy Agent V178 审核

基线为 [V177 源码](https://github.com/C666249/LunaxyMusic/tree/014df95f0afd7714ce9bdf9957ee874f7244ffd3)。Android 工程在仓库根目录，构建读取 app/src/main。历史 qa/android-project 快照未参与本次构建。

## 故障复现

输入「把你上面的这几首新建一个歌单，叫做Agent推荐，然后把这几首歌放进去」。V177 的任务集合是「推荐候选歌曲」与通用歌单编辑。创建语法只识别动词起句，无引号的名称又参与了推荐关键词匹配。名称未绑定时应用按权限规则隐藏所有歌单写工具，仍允许相似检索与读取。读取不存在的歌单无法满足创建目标。即便增加轮数，模型也不会取得缺失的权限。截图能证明五次读取和最后一次失败，无法还原当时的 HTTP 报文。

另一个独立问题发生在前一轮。既读历史又做推荐时，只有单步任务能把顺序交给下一轮。裸文本可能重排或增加歌曲，多个种子的检索也只保留了末次结果。测试让总结故意返回虚构歌名，V177 会显示该文本。

## 处理链路与边界

| 环节 | V178 的行为 |
| --- | --- |
| 输入与权限 | AgentResultPlaylist 先分开来源、序号、歌单名和新建或已有目标。只接收完整肯定句。精确数量与列表不符、复合限制无法解释时停止写入。 |
| 推荐结果 | AgentTask 按回执出现顺序合并已核实的曲目，去重，最多展示 20 首。只在纯推荐或结合近期记录、画像的只读任务使用。界面排序与下一轮共用 Display。 |
| 执行 | AgentPlaylistDraft 先校验全部录音引用，再由 AgentGoalLoop 按依赖派发创建、加入、回读。用户已经指定整组或明确序号时无需再请求模型。已有目标不能补建。 |
| 冲突 | 同名本地目标须明确选择。提交再次比较 ID、名称、来源、创建时间与完整曲序。已经存在的歌曲不重复写入。导入歌单不自动作为可写目标。 |
| 中断 | 写入前保存断点，加入回执不确定时仅以原 ID 复核，不重放写入。分步执行并非跨存储事务，若已创建但加歌失败可能留下空歌单，不自动删除。 |
| 会话 | 结果仅保留在当前运行时，沿用 20 分钟列表有效期和 5 分钟单次选择有效期。切换会话、模型配置或重启后不从历史对话重建写入权限。 |
| 协议 | 沿用 AgentNativeWire 对结束原因、流式分片、完整参数和调用 ID 的验证。非法提案不进入确认流程。参考 [Agnes](https://www.agnes-ai.com/en/docs/agnes-30-flash) 和 [DeepSeek](https://api-docs.deepseek.com/guides/tool_calls/)。 |
| 交互 | 对模糊的整组指代、缺失来源、同名目标提供选项。排队和收藏须核对曲目再确认。编辑撤销旧选择，保留已有草稿。等待选择时一次排版，跟随最新消息时随卡片裁剪调整滚动位置，用户翻阅历史时不抢滚动。 |

## 可复验项目

- tests/V158PlaylistCreationTest.py 包含 AgentContinuation178，走真实模型客户端、运行时、注册表和 LibraryStore。模拟 HTTPS、设备与曲库，覆盖两种协议、三步写入、缺失来源、选歌顺序、数量、冲突、取消、重复加入、回执丢失和目标变化。由现有 Stable Actions 调用。
- tests/V157NativeWireTest.py、tests/AgentQueueIntentAndPositionTest.py、tests/V152AgentRuntimeTest.py、tests/V171NamedQueueMoveTest.py、tests/V154ChoicePanelTest.py 覆盖传输、工具权限、播放器和界面契约。
- 在全新 Android 15 x86_64 模拟器运行 V154ChoiceInstrumentation，使用 isolated_emulator=1 与 v178_continuation=1。真实输入框、真实本地歌单、五首固定曲库数据，检查回读顺序、卡片中间帧裁剪、键盘、撤销、编辑和再次查看。
- 未做实体设备帧率对比、在线模型实测或历史聊天中自由文本歌名的自动补全。自然语言支持仍有边界，未匹配的复杂句可能需要重新说明。

## 发布

Stable 版本码 1772 → 1782。沿用 com.xingyu.music 与 stable-signing，历史 APK 的 SHA-256 证书指纹为 57ad983bf70aec4d668d2a0e6f7ea850afd0f0724f021f926372bf27b28eeddb。未修改签名材料、播放链、存储格式或更新通道。
