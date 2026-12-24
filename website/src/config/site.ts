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
  version: 'v1.0.41',
  versionCode: 141,
  releaseDate: '2026-12-24',
  minRequirement: {
    zh: 'PICO Space Pro (B3110) · PICO OS 6.3+ · Android API 35 (arm64-v8a)',
    en: 'PICO Space Pro (B3110) · PICO OS 6.3+ · Android API 35 (arm64-v8a)',
  },
  apkFileName: 'PureVideo-v1.0.41-arm64-v8a.apk',
  apkSize: '23.94 MiB',
  apkSha256: 'f9e0208e1da5f48065638095cab7d7e3afb66c87a69bfdc19322c202cab04b08',
  releaseSummary: {
    zh: '为 Emby / Jellyfin 媒体库带来统一客户端标识与 7 条底层请求链路收口（支持「默认 / 兼容 / 自定义」三态切换，彻底修复默认裸 OkHttp UA 与跨源 302 跳转丢失 UA 问题，同步覆盖接口、封面、字幕、播放流、离线下载与蓝光原盘读取），并新增原位「编辑当前来源」入口（免重输凭据、保持原设备 ID 不变）。',
    en: 'Unified client identity and 7-path HTTP/302 header policy for Emby & Jellyfin libraries (Default / Compatible / Custom modes, replacing raw OkHttp UA and preserving User-Agent across cross-origin 302 redirects across API, artwork, subtitles, streams, offline downloads, and Blu-ray reads), plus in-place Edit Source support preserving DeviceId.',
  },
  links: {
    downloadUrl: 'https://github.com/njzydark/PureVideo/releases/download/v1.0.41/PureVideo-v1.0.41-arm64-v8a.apk',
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
