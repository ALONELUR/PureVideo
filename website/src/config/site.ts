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
  version: 'v1.0.45',
  versionCode: 145,
  releaseDate: '2026-12-25',
  minRequirement: {
    zh: 'PICO Space Pro (B3110) · PICO OS 6.3+ · Android API 35 (arm64-v8a)',
    en: 'PICO Space Pro (B3110) · PICO OS 6.3+ · Android API 35 (arm64-v8a)',
  },
  apkFileName: 'PureVideo-v1.0.45-arm64-v8a.apk',
  apkSize: '52.39 MiB',
  apkSha256: '74e57c19e27365b19eaf47bfd06b9f22a3dd6a009269283b2a950cbfa434e2e6',
  releaseSummary: {
    zh: '添加 SMB 来源现支持留空共享名称，连接后自动列出服务器所有可见共享文件夹，点击即可浏览播放（特别感谢社区贡献者 @qijipossible 的 PR #3）；同时延续 v1.0.43–v1.0.44 的原生 Mono2Stereo 实时 2D 转 3D、默认影院环绕声场、高清字幕与 B 站多 P 自动定位。',
    en: 'Adding an SMB source now supports leaving the share name blank to automatically list all visible disk shares on the server (special thanks to community contributor @qijipossible for PR #3); builds on v1.0.43–v1.0.44 B3110 native Mono2Stereo 2D-to-3D, AMBIENT surround audio, crisp subtitles, and Bilibili multi-part auto-scroll.',
  },
  links: {
    downloadUrl: 'https://github.com/njzydark/PureVideo/releases/download/v1.0.45/PureVideo-v1.0.45-arm64-v8a.apk',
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
