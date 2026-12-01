# Lunaxy Music V106 Stable · 源码交付说明

## 本轮变更（基于 V105）

1. 保留每日推荐自然日缓存和进入页面时检查日期的行为，**没有修改推荐算法**。
2. 权限请求卡片更窄、更低，精简了辅助文字和边距。保留确认/取消授权闭环。
3. 九点思考动画与工具状态圆弧、连续绘制勾号缩小到接近文字高度。状态与展开逻辑保留。
4. “加入接下来播放”默认紧跟当前歌曲（播放器原来已有）。新增任意队列位置插入一首或多首曲目的 Agent 参数，支持 `insert_index`、`after_track_number`、`before_track_number`，明确区分索引从 0 开始和用户序号从 1 开始。按顺序添加，不重启当前播放。
5. 修复 TLS 错误的信息呈现：`Trust anchor for certification path not found` 改为明确的证书诊断说明，并在 Agent 设置中增加**手动**切换官方备用线路 `https://apihub.agnes-ai.cn/v1` 的入口，必须由用户主动点击“保存并测试连接”才切换。原始 Agnes 地址仍是 `https://apihub.agnes-ai.com/v1`。

## 证书故障与安全边界

- 对比 V104→V105 的 `AgentRuntime.java`、`Http.java`、`AgentConfigStore.java` 和 `AndroidManifest.xml`，它们逐字节一致；V105 屏幕滚动本身不是已证实的 HTTPS 证书故障成因。
- **绝不关闭 Android TLS 证书验证、不接受所有服务端证书、不关闭域名校验**。
- 当前构建环境无法直接连通 Agnes API，无法确认当前服务端证书链是否正常；切换官方备用线路只是可供用户验证的恢复路径，不能保证一定解决所有设备问题。
- 如果主、备用线路都失败，请先检查设备日期、系统证书、VPN、抓包代理、HTTPS 扫描和当前网络，并对比 V104 与 V105 是否在同一网络连接。
- 因为切换线路会改变 API Key 发送目的域名，所以此切换只由用户主动选择并保存。

## 保护与测试

- `AgentRuntime.java` 与 V105 的 SHA256 相同；受保护播放链保留 61 项锁定检查。
- Stable：52/52 源码回归脚本通过；新增 V106 TLS Java 模拟（6 项）、队列位置 Java 模拟（17 项）；修改的 10 个 Java 文件通过解析检查。
- 本次未进行完整 Android SDK APK 构建，也未在目标手机上执行真实 TLS 握手或音乐队列真机测试。
- Stable 保留包名 `com.xingyu.music`。覆盖安装且保留本地数据要求签名证书与旧 Stable 相同，不要直接卸载旧版。
