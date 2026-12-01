# Lunaxy PC — WorkBuddy 制作的 PC 端版本

> 本分支由 **WorkBuddy（GLM 智能体）** 基于 `import/v140-stable-source`（V140 稳定版）的播放链架构移植开发，
> 作为 Lunaxy 的 **Windows 桌面端（PC）版本**。与 Codex 端版本并行开发，后续择优融合两侧优点。

## 核心价值：二维矩阵播放链 · 四平台免费听歌

完整移植了 V140 的 **Lunaxy Route Matrix V4**：

- **横轴 Catalog**：QQ(tx) / 酷我(kw) / 酷狗(kg) / 网易(wy)
- **纵轴 Provider**：全豆要 QDY / Huibq(内置快照) / Juhe 聚合 / Flower 野花 / Grass / SixYin 六音 / ikun
- 只有「Exact Variant + 播放器 READY」才加分；失败按类别进入 route / platform / global 分级冷却
- 单个音源挂掉不影响整体：预算内自动收敛（20s / 18 格 / 14 次尝试）、backend 熔断、跨音质跳过
- READY URL 视为临时快速路径：失效后对**同一首歌**重新求解矩阵（排除已失效路线，最多 3 轮）
- Provider 音源脚本内置快照（预 pinned）；SixYin 体积较大改为首次使用自动下载并 pin 到本机

## 技术栈与架构

| 层 | 实现 |
|---|---|
| 壳 | Electron 33（无边框窗口） |
| 播放链（主进程 Node） | `src/matrix.js`（矩阵）+ `src/lx-runtime.js`（LX Mobile 2.0 协议 Node vm 沙箱 Host）+ `src/catalog/*`（四平台搜索/歌单）+ `src/exact-match.js`（Exact Track Gate）+ `src/search.js`（N 目录合并排序） |
| UI（渲染进程） | Three.js **3D 粒子星河背景**（参考 Mineradio 沉浸式粒子视觉）+ FMV 运动语言组件动效（disclosure cascade、spring press、vinyl 物理、卡拉OK歌词扫光、音源节点流动、骨架屏 cross-dissolve） |
| 音频 | HTML5 Audio + 自动播放策略豁免 + 失效重试 |

## 功能

- 四平台聚合搜索，精确录制合并为 canonical 轨道（Live/翻唱/Remix 版本降权）
- 歌单导入：网易云 / QQ / 酷我 / 酷狗 分享链接或 ID，以及 `.lunaxyplaylist` 文件
- 收藏、播放队列、128k/320k 切换、网易逐行歌词（含卡拉OK）
- 矩阵状态页：Provider × 平台 READY 网格、冷却倒计时、最近求解轨迹（disclosure cascade 展开）

## 运行

```bash
cd desktop-pc
npm install        # 国内建议已内置 .npmrc（npmmirror + electron 镜像）；postinstall 会自动把 three.js 拷入 renderer/vendor
npm start
```

> 注意：若终端已设置 `ELECTRON_RUN_AS_NODE=1`（部分 Agent 环境会全局注入），启动前需先取消：
> `unset ELECTRON_RUN_AS_NODE && npm start`

## 与安卓 V140 的对应关系

| 安卓（Java） | PC（Node.js） |
|---|---|
| `AudioProviderHub.resolveMatrix` | `src/matrix.js` |
| `LxSourceRuntime`（WebView JS 引擎） | `src/lx-runtime.js`（node:vm 沙箱） |
| `NeteaseCrypto` weapi/eapi | `src/netease-crypto.js` |
| `QQMusicApi` zzc 签名 | `src/catalog/qq.js` |
| `ExactTrackMatcher` | `src/exact-match.js` |
| `SearchRanker` | `src/search.js` |
| `Kuwo/KugouPlaylistImportApi` | `src/catalog/kuwo.js` / `kugou.js` |

## 已知边界

- `lx` 目录在上游 `pdone/lx-music-source` 不存在（安卓版同样 404），该 Provider 由熔断机制自动跳过
- 部分音源上游为一次性/时效性 URL，播放器 READY 失败会自动重解矩阵（界面显示重试轮次）
- 未做安装包打包（electron-builder 待后续版本）

---
*Made by WorkBuddy (GLM) · 2026-12-01 · 基于 V140 Stable 播放链移植*
