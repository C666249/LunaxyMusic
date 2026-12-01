# Lunaxy Music V117 — 透视式空间转场（默认）

## 基线
- 逐渠道分别以 **V116 Beta / V116 Stable** 源码为基线。
- 本轮正式 Java 源码**只改 `PrivateRadioDeckView.java`**；Agent Runtime、Agent 工具与授权、网络、播放器、下载、收藏、数据库、推荐引擎、全局星空与 MainActivity 原件不变。

## 新增第三种模式
- 原有「前景翻开」（V115）、「双面立方体」（V113）完整保留。
- 选择器第三项「透视式空间转场」，默认使用。
- 播放页向右以 -73° 旋转并逐渐退场；发现队列从左侧 +73° 旋转进入。两者随拖动连续变化，不进行半程页面换层。
- 两张直角画布使用半透明表面；原 `appRoot` 星空始终在背景层**不参与旋转**。本模式禁用前景附加星空和队列全屏不透明底幕。
- 左侧 1/3 边缘手势、松手弹性回弹、系统返回、队列点击播放、歌词翻面等行为保持 V116。
- 「减少动画」开启时瞬时切换页面，避免 3D 运动。
- 转场设置仍在原 `private_radio_visual_preferences` SharedPreferences 内；使用 `transition_mode_v117` 新键确保所有从 V116 升级的设备**第一次默认新模式**，之后记住用户选项。不会清空原偏好或读写听歌数据。

## 版本及签名
- Beta: `com.xingyu.music.beta1`，`1171`，`117-beta`。
- Stable: `com.xingyu.music`，`1172`，`117-stable`。
- Stable 继续使用旧版相同签名证书覆盖安装，**不要卸载旧 Stable**。
- ZIP 不内置生产签名密钥；APK 需另行构建与真机检查。
