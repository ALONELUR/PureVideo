# PureVideo v1.0.38 · 正式版验收报告与里程碑总表

2026-12-23 · 目标平台：PICO Space Pro (`B3110` / Android API 35 / `arm64-v8a`)  
技术栈：Kotlin `2.1.20` · Jetpack Compose Spatial · PICO Spatial SDK `6.3.4` · Media3 `1.6.1` · `PureMvc.aar`（`SpaceMvcEngine` 多线程 3D MVC + Triple-Buffered GLES 3.0）· 原生 `libpureass.so`（`libass 0.17.3 + harfbuzz + fribidi + freetype`）· `smbj 0.14.0`（4 路无锁并行 SMB 3.1.1 + 32 MiB LRU）· FFmpeg JNI  
包名：`dev.njzy.purevideo` · 版本：**`1.0.38` (`versionCode = 138`)** · R8 Release + APK Signature Scheme v3 + 全量 16 KiB 对齐

> 早期版本的完整功能细节、B3110 硬件探针数据与历史截图矩阵已全部归档至 **[docs/CHANGELOG.md](docs/CHANGELOG.md)**。

---

## 1. 当前正式版交付与完整性校验（`v1.0.38`）

| 校验项 | 结果 |
| --- | --- |
| **Release APK 大小** | `24,557,627` 字节（`23.42 MiB`） |
| **SHA-256** | `94039bbc05ac3bc8ba978612dbd9b2135e704b6a7fc173b34b729302f58f6119` |
| **包体元数据（`aapt2`）** | `dev.njzy.purevideo` · `versionName = 1.0.38` · `versionCode = 138` · `minSdk = 35` · `targetSdk = 35` · 5 档多密度图标（`mdpi..xxxhdpi`） |
| **签名与 16 KiB 对齐** | `apksigner verify` v3 PASS · `zipalign -c -P 16 4` PASS · 全部 7 个 `arm64-v8a` `.so`（含 `libpureass.so`、`libpuremvc.so`、`libedge264mvc.so`）均为 `PT_LOAD 0x4000` |
| **JVM 单元测试** | **92 / 92 PASS**（`0 failures`, `0 errors`, `0 skipped`，Release & Debug 全量通过） |

---

## 2. `v1.0.34`–`v1.0.38` 核心升级与真机实证概要

1. **统一分辨率数据源与宽幅精准分档（`v1.0.38`）**：引入 `VideoResolutionTracker` / `resolveCanonicalVideoDimensions()` / `formatVideoResolutionBadge()` / `formatVideoSourceInfo()`，统一底控与右侧技术面板对 `8K/4K/2K/1080P/720P`（含 2.39:1 宽幅裁切）的判定；4K 杜比视界在 B3110 硬解输出 `2560×1440` 时底控准确保留 `4K`，右侧诊断透明标注 `3840 × 2160（解码输出 2560×1440）`。
2. **2D & 3D MVC 自动去黑边防抖锁死 + 非 BT.2020 HDR 兜底（`v1.0.37`）**：2D `Eyes.kt` 升级 `36×144` FBO、侧翼抗字幕/噪点采样、标准画幅吸附与单调时钟防抖（`2.2s` 首锁、禁止暗场加深、`3.5s` IMAX 解锁、`10s` 冷却期、`initialActive` 重建继承）；3D MVC `SpaceMvcEngine`（`PureMvc.aar`）严禁检测失败返回 `0.0f`（必须返回 `false` 保持锁定），并落地 `2.40:1` 吸附与 `~3s` 解锁/`~9s` 冷却期；保留 `uBt2020 == 0` 非 BT.2020 PQ/HLG 原色直通兜底。
3. **B3110 真机 5 项实测根修（`v1.0.36`）**：杜比视界 DM v4.0（`BT.2020 + POWER gamma 2.16`）开特效改走 `DV_RGBA16F + SCRGB_LINEAR (0x3350)` 与 `pow(sampled, 2.16) → bt2020ToExtendedSrgbLinear()`，与零拷贝色差降至 `~1.3/255`；摘下头显自动暂停仅认 `TYPE_PROXIMITY`（`450 ms`）+ `ACTION_SCREEN_OFF`，消除多窗口误停；补齐 Emby `EnableThemeSongs/Videos` + 伪 `theme.strm` 提取隐藏 + 跨主机 302 剥离鉴权头；修复合并动画库空封面回退与 Android 16 `ImageDecoder` 解码；补齐 5 档多密度图标。
4. **纯黑影院定向空间幕布动效（`v1.0.35`）**：改用程序化 `-Z → +Z` 极轴球体与 `PICO_BITMAP_TEXTURE_V_FLIPPED = true`，实现开启前→后包裹（`760 ms`）、关闭后→前消散（`680 ms`）的单 Stage 零闪过渡。
5. **CaptionBar 显隐联动与窗口比例收敛（`v1.0.34`）**：`CaptionBarType`（`Default` / `AutomaticHide`）随控条同步显隐；严格执行 `NonUniformResizable → resizeCurrentWindowContainer → 收敛 → UniformResizable` 根除比例锁死空隙。

---

## 3. 版本演进里程碑总表（`v1.0.0` → `v1.0.38`）

> 每版详尽技术细节、硬件实证与历史实拍链接请查阅 **[docs/CHANGELOG.md](docs/CHANGELOG.md)**。

| 版本 | `versionCode` | 核心里程碑 |
| --- | :---: | --- |
| **v1.0.38** | 138 | 统一底控与右侧诊断分辨率单一真相来源（`VideoResolutionTracker`）· 补齐 `8K/4K/2K/1080P/720P` 宽幅精准分档与解码缩放透明标注（92 单测） |
| **v1.0.37** | 137 | 彻底根治自动去黑边频繁闪烁与窗口跳变（2D `Eyes.kt` `36×144` FBO + 单调防抖锁死 + 重建继承；3D MVC `PureMvc.aar` 禁返 `0.0f` + `2.40:1` 吸附 + 冷却期）· 补齐非 BT.2020 PQ/HLG 原色兜底 |
| **v1.0.36** | 136 | B3110 真机 5 项实测根修：杜比视界 DM v4.0 (`BT.2020 + gamma 2.16`) 开特效走 `DV_RGBA16F + SCRGB_LINEAR`（色差降至 `~1.3/255`）· 自动暂停仅认 `TYPE_PROXIMITY` + `ACTION_SCREEN_OFF` 免疫透视多窗口误停 · Emby 主题曲 + 伪 `theme.strm` 隐藏 · 合并动画库季封面回退 + `ImageDecoder` · 5 档多密度图标 |
| **v1.0.35** | 135 | 纯黑影院定向空间幕布动效：程序化 `-Z → +Z` 极轴球体 + `PICO_BITMAP_TEXTURE_V_FLIPPED` 实现前→后包裹（`760 ms`）/ 后→前消散（`680 ms`）单 Stage 零闪过渡 |
| **v1.0.34** | 134 | 系统底部 `CaptionBarType` 随播放控制条显隐联动 · 严格串行 `NonUniformResizable → resize → 收敛 → UniformResizable` 根除窗口比例锁死空隙 |
| **v1.0.33** | 133 | 摘下头显自动暂停初版（`HeadsetPresenceMonitor` `450 ms` 防抖状态机、兼容 Media3 与 3D MVC 双引擎、全局开关与旧版 Gson 向后兼容，87 单测） |
| **v1.0.32** | 132 | 高铁/无网级离线缓存与断点续传引擎（HTTP Range 206/200 + 302 过期自动刷新 + SMB 分块续传 + 2 GiB 安全余量门禁 + 外挂字幕/海报同步缓存）· Android 15 `dataSync` 前台服务 + 系统通知栏实时进度/网速与点击深链直达「离线缓存」· 克制右上角/季行/文件行尾下载入口 + 内置零网络源 + 断网智能引流 + 已缓存优先本地秒播（85 单测） |
| **v1.0.31** | 131 | 全新 C1「双层空间光学棱镜」Display P3 3 层 3D 空间图标（3 层满精度 SDF + 主屏/窗口栏空间实拍验收）· Emby/Jellyfin `.strm` 与 302 反代 `PlaybackInfo` + 安全容器后缀起播兼容加固（80 单测） |
| **v1.0.30** | 130 | 首页 Hero 5 片精选轮播 + 氛围色同步过渡 + 竖版柔焦兜底 · 续看卡片「剩余 XX 分钟」· 顶栏超 5 库「更多 ⌄」烟熏毛玻璃自动收纳（79 单测） |
| **v1.0.29** | 129 | 全套手绘单色品牌图标（Emby/Jellyfin/B 站/WebDAV）· 启播右上角杜比/HDR/3D 激活微标 · 左侧 `304dp +26°` 多季选集浮窗 · 电影详情演职员与相似推荐 · 片头片尾一键跳过 · 搜索历史 · 文件名智能清洗 |
| **v1.0.28** | 128 | 统一 `18dp` 银白电影微章 + 实心双 D 标 + 动态 3 态空间场景图标 · 根修眼控音量弹层与 `STREAM_MUSIC` 实时双向同步 · 2D/3D 设置严格隔离 · 多版本差异卡 · Emby `ClearLogo` / `ThemeMedia` · 左侧独立选集浮窗 · B 站无限滚动与下拉刷新 · 文件列表/网格切换 |
| **v1.0.27** | 127 | 彻底重构播放器 3 层设置持久化架构（Tier 1 会话态自动重置/识别 · Tier 2 单片 `pos/audio/text` · Tier 3 全局偏好），零跨片污染 |
| **v1.0.26** | 126 | 3D MVC 原盘预热句柄零拷贝移交（`open_ms = 0`）· 播放中开关羽化/柔光 0ms 零重建热切 · `AuthReader` `256 KiB` 随机探测根治预读风暴（续播首帧提速 6×）· 3D 独立默认去黑边 |
| **v1.0.25** | 125 | 根治羽化/柔光 90° 深度空洞：透明视频显式 `depthWrite = false` + 严格分层（`-36dp` / `-0.008f` / `-0.004f`）· 永不清零物理圆角 · `PhotonGlowBitmapRenderer` 升级圆角矩形 SDF |
| **v1.0.24** | 124 | B3110 硬件攻关：纯黑影院零拷贝 `P010` 蓝噪声抖动前遮罩羽化 · `trimMarginRect` 2D 零拷贝裁切 · 杜比视界 `DV_RGBA16F` 保真 · 探针 A/B/C 硬件实证 |
| **v1.0.23** | 123 | HDR 方案 A 默认关 2D 自动去黑边保障零拷贝 + 滞回防抖 `BlackBarStabilizer` · 屏后无裁切 `Augment` Photon 柔光 · 眼控大热区滑轨与互斥浮层 |
| **v1.0.22** | 122 | 默认 HDR 切至原生直通 `PASSTHROUGH` · B3110 实证落地 GLES 3.0 `RGBA16F + SCRGB_LINEAR (0x3350)` 线性 HDR 空间特效管线，攻克 `BT2020_PQ` 暗场抬灰 |
| **v1.0.21** | 121 | B3110 HDR 直通旁路与高通 `HW_SDR_LIFT` 校准 · 底控 5 键镜像对称 + `+7°` 前倾校正 · 单 Stage 双球面零闪纯黑影院并解锁系统沉浸滑块 |
| **v1.0.20** | 120 | 全沉浸纯黑影院光学幕布平滑过渡 · 手部透视实时开关 · 播放态窗口底标 `AutomaticHide` 自动隐藏 |
| **v1.0.19** | 119 | 引用计数 `SmbSessionPool` + 4 路并行 SMB 3.1.1 流水线（峰值 `34.55 MB/s`）· 32 MiB LRU 无锁 `SmbMvcBlockSource` · OpenList WebDAV 302 与 Frame-0 自动选轨外挂字幕 |
| **v1.0.18** | 118 | 零权限 44dp 眼控进度条 · 自编译原生 `libpureass.so`（外挂/MKV 内嵌 ASS + 内嵌字体扫描）· 多编码字幕转 UTF-8 · PGS Seek 恢复 · 倍速与连播 · SMB 一级源 · SEI 3D 自动识别 |
| **v1.0.17** | 117 | 固定 `windowConstraints` + `configChanges` 根修返回黑区与重建 · 播放态 `UniformResizable` + 拖拽比例贴合 |
| **v1.0.16** | 116 | HDR/DV/HDR Vivid 硬件映射零双重映射 + BT.2390-10 MaxRGB 色准重做 · PICO 空间音频主线程绑定修复与 5.1/7.1 `AMBIENT` 环绕声 |
| **v1.0.15** | 115 | 纯净无角标海报墙收口（`resolveCardCoverOverlays`） |
| **v1.0.14** | 114 | 首页 Hero `78%` 视差延展与克制智能氛围取色漫染 |
| **v1.0.13** | 113 | 一级 Jellyfin 媒体库支持 · 电影详情页全量满窗全屏化 |
| **v1.0.12** | 112 | 移除 `swap` 持久化 · 每次打开自动识别 3D 布局与眼序 |
| **v1.0.11** | 111 | 3D `DisplayMode.STEREO` + `±15%` 视差防晕 · 3D 银幕真空间碰撞盒眼控点击 |
| **v1.0.10** | 110 | 双窗口持久化 · 四边黑边自动裁切 · `24×14` 色场与 C2 五次羽化 · 详情页保留顶栏 · 分层文档体系 |
| **v1.0.9** | 109 | 3D MVC `bdav_demuxer` PPS 修复 · `DtsHdFramer` 无损 5.1 出声 · AC-3 稳锁 `24.0 fps` · Frame-0 HDR10 映射 |
| **v1.0.8** | 108 | UI 11 项硬伤收口 · `56×56` 极简 Loading 光球 · 等高双翼与对称底控 |
| **v1.0.7** | 107 | 全端单层真通透中性烟熏光学玻璃 · `48dp` 三段悬浮顶栏 · 左翼 `+28°` 气泡侧边弹幕流 |
| **v1.0.6** | 106 | B 站大会员登录 · `BiliChunkedDataSource` 2 MiB 分片 · 4K/DV/Atmos 原位切换 · 右翼 `-20°` 原生评论 |
| **v1.0.5** | 105 | 杜比视界 Profile 8.1 解码协商与 HEVC Main10 回退 · 实时 GPU BT.2020 色调映射 |
| **v1.0.4** | 104 | 实时网速与 3 次退避自动重试 · `CustomHover` 眼控重构 · 字幕/PGS/弹幕锁定 `fittedRect` |
| **v1.0.3** | 103 | Emby 完整影视库重构（海报墙/合集/剧集季集/Hero）· 47 GiB 3D 原盘压测 |
| **v1.0.2** | 102 | `SpaceMvcEngine` v2 三阶段多线程 + 32 MiB 异步预读 + Double PBO GLES 3.0 |
| **v1.0.1** | 101 | 确立电影级深邃暗玻璃空间美学 |
| **v1.0.0** | 100 | 合入 3D MVC ISO 引擎、v3 持久化正式签名与 16 KiB 对齐生产首版 |
