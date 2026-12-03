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
- 歌单导入：网易云 / QQ / 酷我 / 酷狗分享链接或 ID。手机导出的 `.lunaxyplaylist` 和 `.lunaxyplaylist.json` 可用「导入文件」打开，也可拖入歌单页。
- 收藏、播放队列、128k/320k 切换、网易逐行歌词（含卡拉OK）
- 矩阵状态页：Provider × 平台 READY 网格、冷却倒计时、最近求解轨迹（disclosure cascade 展开）

## 界面与动效（v1.1）

- **两套背景星河**：`螺旋星河`（3 条旋臂 + 星云团块 + 亮核）与 `微光尘埃`（稀疏星尘 + 侧边一团尘云），在左下角「外观」里切换，选择记在 `localStorage`
- **跟随封面配色**：开启后由主进程用 `nativeImage` 解码当前封面并取主色，实时给星河换色相（避开渲染进程跨域画布限制，带颜色过渡）
- **播放详情页**：点击播放条进入，中央 3D 星河 + 逐行歌词；按住拖动旋转视角、滚轮缩放、双击或左上角玻璃键返回；顶部标题与底部迷你条只在鼠标活动时浮现
- **迷你播放键**：无外圆，三角形通过 SVG `d` 路径插值「生长」成两条竖杠，与上一首/下一首图标共用一条中心线
- **果冻 Tab**：左侧发现/歌单/收藏/矩阵共享一块高亮片，平移时带非对称圆角形变；切换页面伴随方向性 `pane-in`
- **右上角放大镜**：点击后向左生长出圆角搜索条，历史记录逐条级联展开（收起时逆序）
- **播放链路指示**：搜索 → 匹配 → 选源 → 播放 四步在右上角推进，成功后渐隐

## 运行

```bash
cd desktop-pc
npm install        # 国内建议已内置 .npmrc（npmmirror + electron 镜像）；postinstall 会自动把 three.js 拷入 renderer/vendor
npm start
```

> 注意：若终端已设置 `ELECTRON_RUN_AS_NODE=1`（部分 Agent 环境会全局注入），启动前需先取消：
> `unset ELECTRON_RUN_AS_NODE && npm start`

## 打包为 Windows EXE（便携版 + 安装版）

`electron-builder` 配置见 `electron-builder.yml`，一次构建同时产出 x64 便携版与 NSIS 安装版：

```bash
cd desktop-pc
npm install            # 已内置 .npmrc：npmmirror + electron 镜像
npm run dist           # = electron-builder --win --x64 --publish never
```

产物位于 `desktop-pc/release/`：

| 文件 | 说明 |
|---|---|
| `Lunaxy-PC-<version>-x64-portable.exe` | 便携版，双击即用，不写注册表、不需要安装 |
| `Lunaxy-PC-Setup-<version>-x64.exe` | 安装版（NSIS），自选安装目录，创建桌面 / 开始菜单快捷方式 |
| `SHA256SUMS.txt` | 两个 EXE 的 SHA256 校验值 |

常用变体：

- `npm run dist:dir` —— 只出 `win-unpacked` 目录，方便本地调试

### 自动构建与发布

在 PC 端齿轮设置中打开「检查更新」可下载 GitHub 发布的新版。更新器只选 `C666249/LunaxyMusic` 的稳定 `pc-v主.次.补丁` Release，并匹配正在运行的便携版或安装版。版本号应和 `desktop-pc/package.json` 及安装包文件名一致。更新包暂存在应用数据目录的 `updates` 子目录，通过 SHA-256 校验后可从设置运行。安装版由安装器读取此前登记的安装位置。

安装版每次启动时会自动清理当前版本及更早版本的缓存安装包。关闭安装器的「运行 Lunaxy PC」选项时，清理会在下次打开应用时进行。提前下载的新版安装包和可直接运行的便携版会保留。

`.github/workflows/desktop-pc-release.yml` 只服务于本 PC 分支：

- 更新 `package.json` 和 `package-lock.json` 的版本后，把 PC 源码提交推送到 `workbuddy/desktop-pc-v1`，再推送指向该提交的 `pc-v<版本号>` tag。GitHub Actions 会构建两个 EXE 和校验清单，再一起发布到 GitHub Releases。
- 手动触发（Actions → Build Lunaxy PC (Windows x64) EXE）→ 可指定发布 tag，或 `publish=false` 只出 Actions 制品
- GitHub Releases 是 PC 交付文件的存放位置。确认应用内更新能识别发布后，本机 `desktop-pc/release/` 的调试包和临时制品可以清理。

工作流只操作 `desktop-pc/**` 与本工作流文件，不会改动安卓端代码和 `main` 分支。

## FMV 组件复用

- 新建歌单标签使用双端弹性下划线。 [Lunaxy 实现](renderer/library-panel.mjs) · [FMV 模块与接入说明](https://github.com/C666249/FMV/blob/d8523b811c1b5001423690314f90c3f761571c4a/skills/fluid-motion-vault/references/motion/lunaxy-tab-underline.md)
- 主页播放条与详情迷你条共享薄边液态玻璃。 [Lunaxy 着色器](renderer/glass-material.mjs) · [Lunaxy 渲染接法](renderer/mini-glass.mjs) · [FMV 模块、预设与接入说明](https://github.com/C666249/FMV/blob/d8523b811c1b5001423690314f90c3f761571c4a/docs/materials/lume-glass/lunaxy-pc-v1/README.md)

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
- 安装包未做代码签名，首次运行可能触发 Windows SmartScreen「未知发布者」提示（更多信息 → 仍要运行）

---
*Made by WorkBuddy (GLM) · 2026-12-01 · 基于 V140 Stable 播放链移植*
