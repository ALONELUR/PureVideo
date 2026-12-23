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
  version: 'v1.0.39',
  versionCode: 139,
  releaseDate: '2026-12-23',
  minRequirement: {
    zh: 'PICO Space Pro (B3110) · PICO OS 6.3+ · Android API 35 (arm64-v8a)',
    en: 'PICO Space Pro (B3110) · PICO OS 6.3+ · Android API 35 (arm64-v8a)',
  },
  apkFileName: 'PureVideo-v1.0.39-arm64-v8a.apk',
  apkSize: '23.47 MiB',
  apkSha256: '3626a05140dbb3b98add66fabebe1dc3eec4b1bae24483a4a89fc8de405a01e6',
  releaseSummary: {
    zh: '新增蓝牙键盘与遥控器快捷键（播放/暂停、±10s/±30s 快进退、系统音量与静音恢复、倍速调节、切集、媒体库滚屏/切栏/搜索与逐层 Esc 返回，支持多窗口焦点与输入法安全隔离），同时将 B 站银幕弹幕升级为 90 Hz VSync 锁相单调时钟与离屏描边精灵缓存，彻底消除弹幕飘动阶梯卡顿与高能掉帧。',
    en: 'Added Bluetooth keyboard and remote shortcuts across both the spatial player and media library (play/pause, ±10s/±30s seek, system volume & mute restore, speed step, episode switch, library scroll/tab switch/search, and layered Esc dismissal with multi-window focus & IME isolation), plus upgraded Bilibili on-screen danmaku to a 90 Hz VSync phase-locked clock with offscreen stroked sprite caching for fluid, stutter-free scrolling.',
  },
  links: {
    downloadUrl: 'https://github.com/njzydark/PureVideo/releases/download/v1.0.39/PureVideo-v1.0.39-arm64-v8a.apk',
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
