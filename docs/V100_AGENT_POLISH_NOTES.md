# Lunaxy Music V100 Beta Agent Polish

本轮重点修复：

1. Agent 历史会话侧栏背景改为整体蓝紫朦胧雾感，不再只是两个角发光。
2. 历史会话的三点菜单、重命名、删除确认，改为自定义雾面弹层，不再使用 Android 系统风格 PopupMenu / AlertDialog。
3. 用户自己发过的消息支持长按：会自动复制到剪贴板，并回填到输入框，便于修改后重发。
4. 写操作授权链增强：
   - Runtime 扩大了对“加入歌单 / 移除这两首歌 / 编辑播放队列”等自然说法的识别。
   - 若仍因安全门被拦截，会在处理过程下方显示一张克制的继续执行卡片，点一下即可继续。
5. remove_songs_from_playlist 工具增强：除了 song_ref，也支持 song_queries（歌手 - 歌名 / 歌名）在目标歌单中严格匹配后移除。

已做的关键测试：
- V981AgentDrawerJavaCompileTest.py
- V99FollowUpAndCatalogSafetyTest.py
- AgentPlaylistQueueToolsRegressionTest.py
- V96AgentToolsJavaIntegrationTest.py
- V96MainBridgeJavaCompileTest.py

说明：当前仍未在本环境完成完整 Android APK 构建，需在 Android Studio 或 GitHub Actions 中继续构建验收。
