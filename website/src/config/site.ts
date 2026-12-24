/**
 * PureVideo 官网统一配置文件
 * ---------------------------------------------------------------------------
 * 集中管理版本号、校验值、下载外链与实录视频路径。
 * 任意外链留空 "" 时自动降级为优雅的本地安装引导态，绝无死链。
 */

export interface SiteConfig {
  readonly appName: string;
  readonly packageName: string;
  readonly version: string;
  readonly versionCode: number;
  readonly releaseDate: string;
  readonly minRequirement: {
    readonly zh: string;
    readonly en: string;
  };
  readonly apkFileName: string;
  readonly apkSize: string;
  readonly apkSha256: string;
  readonly releaseSummary?: {
    readonly zh: string;
    readonly en: string;
  };
  readonly links: {
    readonly downloadUrl: string;
    readonly githubReleasesUrl: string;
    readonly githubRepoUrl: string;
    readonly communityUrl: string;
    readonly changelogUrl: string;
    readonly feedbackUrl: string;
  };
  readonly videos: {
    /** Hero 首屏宣传片（内嵌同步音轨，留空时显示静态首页巨幕；填入路径后滚入浮起自动播放） */
    readonly heroPromoMp4: string;
    readonly heroPromoPoster: string;
    readonly photonGlowMp4: string;
    readonly photonGlowPoster: string;
  };
}

export const SITE_CONFIG: SiteConfig = {
  appName: 'PureVideo',
  packageName: 'dev.njzy.purevideo',
  version: 'v1.0.42',
  versionCode: 142,
  releaseDate: '2026-12-24',
  minRequirement: {
    zh: 'PICO Space Pro (B3110) · PICO OS 6.3+ · Android API 35 (arm64-v8a)',
    en: 'PICO Space Pro (B3110) · PICO OS 6.3+ · Android API 35 (arm64-v8a)',
  },
  apkFileName: 'PureVideo-v1.0.42-arm64-v8a.apk',
  apkSize: '23.95 MiB',
  apkSha256: '15a1e8a6a5a3aaed09785ffd9e2e2f6e473fe939e7b8cc13c1175ecc89785b0e',
  releaseSummary: {
    zh: '新增 B 站自带外挂字幕支持（人工 CC 默认开启、AI 字幕可选，BCC JSON 自动转译 WebVTT）；根修 2D 播放下弹幕与字幕默认前浮导致的微调焦疲劳，改为 0 dp 贴合画面并提供独立「弹幕景深」；首创无底框左右柔羽渐隐「银幕上方」空间弹幕（支持 2–5 行防碰撞、0°–35° 上方倾角与全局持久化），同步升级画内弹幕默认 100% 清透亮度与 Medium 字重。',
    en: 'Added Bilibili external CC & AI subtitle support (automatic BCC JSON to WebVTT conversion), aligned 2D subtitles and danmaku coplanar at 0 dp with independent Danmaku Depth (0–24 dp) to eliminate binocular focus shift, and introduced frameless edge-feathered Above-Screen Spatial Danmaku (2–5 collision-free rows, 0°–35° tilt, Tier-3 persistence) with crisp 100% brightness & Medium typography defaults.',
  },
  links: {
    downloadUrl: 'https://github.com/njzydark/PureVideo/releases/download/v1.0.42/PureVideo-v1.0.42-arm64-v8a.apk',
    githubReleasesUrl: 'https://github.com/njzydark/PureVideo/releases',
    githubRepoUrl: 'https://github.com/njzydark/PureVideo',
    communityUrl: '',
    changelogUrl: 'https://github.com/njzydark/PureVideo/blob/main/docs/CHANGELOG.md',
    feedbackUrl: 'https://github.com/njzydark/PureVideo/issues',
  },
  videos: {
    heroPromoMp4: './assets/videos/hero-promo.mp4',
    heroPromoPoster: './assets/screens/library-home.webp',
    photonGlowMp4: './assets/videos/photon-glow-demo.mp4',
    photonGlowPoster: './assets/videos/photon-glow-poster.webp',
  },
};

export function hasLink(url: string): boolean {
  return url.trim().length > 0;
}
