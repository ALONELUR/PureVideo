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
  version: 'v1.0.43',
  versionCode: 143,
  releaseDate: '2026-12-25',
  minRequirement: {
    zh: 'PICO Space Pro (B3110) · PICO OS 6.3+ · Android API 35 (arm64-v8a)',
    en: 'PICO Space Pro (B3110) · PICO OS 6.3+ · Android API 35 (arm64-v8a)',
  },
  apkFileName: 'PureVideo-v1.0.43-arm64-v8a.apk',
  apkSize: '52.31 MiB',
  apkSha256: '7c42058afda84b406d3cbb7d630e0ea33eddc20498b4c2d18f8c38f6b2310688',
  releaseSummary: {
    zh: '接入 B3110 原生 Mono2Stereo 实时 2D 转 3D 管线（QNN HTP V81 硬件推理，模型零入包自动从系统播放器提取，支持柔和/标准/强烈三档强度并完整保留 HDR、羽化圆角与 PhotonGlow 动态柔光，异常自动回退 2D）；播放器音频默认升级为 AMBIENT 影院环绕声场；影院文本字幕全面升级为 34 sp / 96% 通透纯白 SemiBold 与柔和光学阴影（老用户默认样式无感升级）。',
    en: 'Integrated B3110 native Mono2Stereo real-time 2D-to-3D pipeline powered by QNN HTP V81 (zero bundled model weights, automatic on-device extraction from the system player, 3 stereo strength levels with full HDR, rounded feathering & PhotonGlow preservation, and automatic 2D fallback); upgraded default spatial audio to AMBIENT cinema surround and refined cinema text subtitles to crisp 34 sp / 96% pure-white SemiBold with optical shadow.',
  },
  links: {
    downloadUrl: 'https://github.com/njzydark/PureVideo/releases/download/v1.0.43/PureVideo-v1.0.43-arm64-v8a.apk',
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
