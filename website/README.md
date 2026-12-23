# PureVideo Official Website

PureVideo 官方产品落地页工程，基于 **Rsbuild (`@rsbuild/core`) + TypeScript + 原生现代 CSS** 构建，零重型框架依赖，产物位于 `dist/`，可直接部署至 Cloudflare Pages、Vercel 或 GitHub Pages。

## 目录结构

```text
website/
├── index.html                   # HTML 模板与默认中英 SEO 元信息
├── rsbuild.config.ts            # Rsbuild 构建配置（相对资源前缀 ./，产物输出 dist/）
├── tsconfig.json                # 严格 TypeScript 配置
├── package.json                 # Rsbuild 脚本与极简依赖
├── public/
│   ├── favicon.png              # 64×64 站点图标
│   ├── apple-touch-icon.png     # 180×180 Apple Touch 图标
│   └── assets/
│       ├── icon/                # 三层 3D 视差空间图标 WebP
│       ├── screens/             # 基于真机实录合成的深色界面展示图，评论区已脱敏
│       └── videos/              # Hero 宣传片、柔光实录与视频海报
└── src/
    ├── config/site.ts           # ★ 统一配置中心（版本号、SHA-256、外链与视频路径）
    ├── i18n/translations.ts     # 中英双语字典、实测规格表与开源致谢清单
    ├── components/icons.ts      # 手绘极简单色 SVG（含官方比例 Dolby Double-D）
    ├── utils/interactions.ts    # 三层立体图标视差、滚动 3D 巨幕展开、滑动 Tab 指示器与玻璃高光
    ├── styles/main.css          # 黑曜石影院暗场与中性烟熏光学玻璃体系
    └── main.ts                  # 应用入口、瞬切中英双语与 localStorage 持久化
```

## 快速开始

```bash
cd website
npm install

# 本地开发预览
npm run dev

# 类型检查 + 生产构建（输出至 website/dist/）
npm run build

# 预览生产静态产物
npm run preview
```

## 统一配置说明（`src/config/site.ts`）

所有发行信息、校验值、下载外链与实录视频路径均集中在 [`src/config/site.ts`](src/config/site.ts)：

- `version` / `versionCode` / `releaseDate` / `apkSize` / `apkSha256`：当前正式版元数据
- `links.downloadUrl` / `githubReleasesUrl` / `githubRepoUrl` / `communityUrl` / `changelogUrl` / `feedbackUrl`：留空时自动降级为安装指引 / 待开放状态，填入真实链接并重新 `npm run build` 即全站生效
- `videos.heroPromoMp4` / `videos.heroPromoPoster` 指定首页宣传片和静态封面。默认封面复用 `library-home.webp`，向下滚动展开后静音播放，返回顶部恢复封面。省流、2G 或减少动态效果模式下可手动播放。
- `videos.photonGlowMp4` / `videos.photonGlowPoster`：真实空间羽化柔光 1080p 循环视频与首帧封面路径

原始界面截图保存在 `preview/source-screens/`，仅用于制作素材，不随站点发布。部署时只发布 `dist/`。

## 部署指南

`rsbuild.config.ts` 已配置 `output.assetPrefix: './'`，静态产物 `dist/` 可直接部署于根域名或任意子路径：

- **Cloudflare Pages / Vercel**：Root Directory 设为 `website`，Build Command 设为 `npm run build`，Output Directory 设为 `dist`。
- **GitHub Pages**：直接发布 `website/dist/`，所有图片与 MP4 视频均以相对路径正常加载。
