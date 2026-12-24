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
  version: 'v1.0.40',
  versionCode: 140,
  releaseDate: '2026-12-24',
  minRequirement: {
    zh: 'PICO Space Pro (B3110) · PICO OS 6.3+ · Android API 35 (arm64-v8a)',
    en: 'PICO Space Pro (B3110) · PICO OS 6.3+ · Android API 35 (arm64-v8a)',
  },
  apkFileName: 'PureVideo-v1.0.40-arm64-v8a.apk',
  apkSize: '23.92 MiB',
  apkSha256: '9eda96a7687fefb0c24fcaf698dd4d241fe04300ba3092192631395a81bda3ca',
  releaseSummary: {
    zh: '全面升级 B 站空间版体验（6 大空间频道、直播 HLS 与 90 Hz 实时弹幕、个人中心与 5 分类搜索、多 CDN 无黑屏热切与 TV/HD 扫码授权赞/币/藏/三连闭环），根修 3D 蓝光原盘 ISO 拖动进度条与乐观防回弹/实时网速提示，上线立体空间爆发交互动效与程序化音效，并全面优化眼动焦点穿透与多端切换流畅度。',
    en: 'Major Bilibili spatial cinema upgrade (6 spatial channels, HLS live streams with 90 Hz live danmaku, personal center, multi-CDN failover, and TV/HD QR auth with full like/coin/favorite/triple sync), fixed 3D Blu-ray ISO seeking with optimistic seek lock and live speed HUD, added stereoscopic 3D interaction bursts with procedural SFX, and refined gaze tracking and window transitions.',
  },
  links: {
    downloadUrl: 'https://github.com/njzydark/PureVideo/releases/download/v1.0.40/PureVideo-v1.0.40-arm64-v8a.apk',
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
