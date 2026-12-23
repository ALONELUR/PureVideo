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
  version: 'v1.0.38',
  versionCode: 138,
  releaseDate: '2026-12-23',
  minRequirement: {
    zh: 'PICO Space Pro (B3110) · PICO OS 6.3+ · Android API 35 (arm64-v8a)',
    en: 'PICO Space Pro (B3110) · PICO OS 6.3+ · Android API 35 (arm64-v8a)',
  },
  apkFileName: 'PureVideo-v1.0.38-arm64-v8a.apk',
  apkSize: '23.42 MiB',
  apkSha256: '94039bbc05ac3bc8ba978612dbd9b2135e704b6a7fc173b34b729302f58f6119',
  releaseSummary: {
    zh: '根治播放器底部控制条分辨率徽章不准及与右侧诊断不一致问题：建立单一真相来源（resolveCanonicalVideoDimensions / formatVideoResolutionBadge / formatVideoSourceInfo / VideoResolutionTracker），片源轨道真实分辨率与解码输出尺寸彻底分离，完整覆盖 8K / 4K / 2K / 1080P / 720P 及 2.39:1 无黑边宽幅封装；针对 B3110 杜比视界硬件解码降采样（如 4K 片源实出 2560×1440）保持底控准确显示 4K 并在诊断透明标注「3840 × 2160（解码输出 2560×1440）」；同步统一 3D MVC、B 站画质与切集/重建播放器清零逻辑，彻底消除分辨率错位与残留。',
    en: 'Eliminated inaccurate bottom-bar resolution badges and mismatches with the right-hand diagnostics panel: introduced a single canonical resolution source of truth (resolveCanonicalVideoDimensions, formatVideoResolutionBadge, formatVideoSourceInfo, VideoResolutionTracker) separating container source dimensions from decoder output dimensions across 8K / 4K / 2K / 1080P / 720P and cropped 2.39:1 widescreen encodes; preserves accurate 4K badges when B3110 Dolby Vision hardware decoding downscales to 2560×1440 while transparently annotating decoder output in diagnostics; unified 3D MVC, Bilibili quality reporting, and clean state resets across episode switches and player rebuilds.',
  },
  links: {
    downloadUrl: 'https://github.com/njzydark/PureVideo/releases/download/v1.0.38/PureVideo-v1.0.38-arm64-v8a.apk',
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
