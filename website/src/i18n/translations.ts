export type Lang = 'zh' | 'en';

export interface LibraryView {
  readonly screen: 'home' | 'detail' | 'cast' | 'series';
  readonly label: string;
  readonly alt: string;
}

export interface SpecQuadrant {
  readonly title: string;
  readonly lines: readonly string[];
}

export interface DeepSpecRow {
  readonly key: string;
  readonly value: string;
}

export interface CopyDict {
  readonly meta: {
    readonly title: string;
    readonly description: string;
  };
  readonly nav: {
    readonly library: string;
    readonly hdr: string;
    readonly mvc3d: string;
    readonly wings: string;
    readonly specs: string;
    readonly ctaDownload: string;
    readonly ctaInstall: string;
    readonly githubLabel: string;
    readonly langToggleLabel: string;
    readonly skipToContent: string;
  };
  readonly hero: {
    readonly headlineLine1: string;
    readonly headlineLine2: string;
    readonly subhead: string;
    readonly primaryCtaDownload: string;
    readonly primaryCtaGuide: string;
    readonly secondaryCtaExplore: string;
    readonly soundtrack: string;
    readonly stageAlt: string;
  };
  readonly library: {
    readonly title: string;
    readonly subtitle: string;
    readonly views: readonly LibraryView[];
    readonly enlarge: string;
  };
  readonly hdr: {
    readonly title: string;
    readonly subtitle: string;
    readonly videoLabel: string;
    readonly stripItems: readonly string[];
  };
  readonly mvc3d: {
    readonly title: string;
    readonly subtitle: string;
    readonly points: readonly string[];
    readonly imageAlt: string;
  };
  readonly wings: {
    readonly title: string;
    readonly subtitle: string;
    readonly mainAlt: string;
    readonly offlineAlt: string;
    readonly offlineTag: string;
    readonly sourcesAlt: string;
    readonly sourcesTag: string;
  };
  readonly specs: {
    readonly title: string;
    readonly quadrants: readonly SpecQuadrant[];
    readonly deepSummary: string;
    readonly deepRows: readonly DeepSpecRow[];
  };
  readonly download: {
    readonly title: string;
    readonly subtitle: string;
    readonly releaseCardTitle: string;
    readonly fieldVersion: string;
    readonly fieldDate: string;
    readonly fieldSystem: string;
    readonly fieldPackage: string;
    readonly fieldSize: string;
    readonly fieldSha: string;
    readonly btnDirectDownload: string;
    readonly btnDownloadComing: string;
    readonly btnReleases: string;
    readonly btnSource: string;
    readonly btnChangelog: string;
    readonly btnFeedback: string;
    readonly btnCommunity: string;
    readonly installGuideHint: string;
    readonly installTitle: string;
    readonly methodHeadsetTitle: string;
    readonly methodHeadsetSteps: readonly string[];
    readonly methodAdbTitle: string;
    readonly adbBadge: string;
    readonly copyCmd: string;
    readonly copiedCmd: string;
  };
  readonly footer: {
    readonly tagline: string;
    readonly creditsTitle: string;
    readonly copyright: string;
    readonly sourceLink: string;
    readonly privacyNote: string;
  };
}

export const TRANSLATIONS: Record<Lang, CopyDict> = {
  zh: {
    meta: {
      title: 'PureVideo — PICO Space Pro 原生播放器',
      description:
        '为 PICO Space Pro 打造的原生播放器。直连 Emby 与 Jellyfin，支持眼手操控、HDR 柔光、3D 蓝光原盘、B 站双翼和离线播放。',
    },
    nav: {
      library: '片库',
      hdr: '画质',
      mvc3d: '3D 原盘',
      wings: '双翼',
      specs: '规格',
      ctaDownload: '下载 APK',
      ctaInstall: '安装指南',
      githubLabel: 'GitHub 源码',
      langToggleLabel: '切换语言',
      skipToContent: '跳至正文',
    },
    hero: {
      headlineLine1: '纯粹观影',
      headlineLine2: '忠于每一帧光影',
      subhead: '在 PICO Space Pro 上，用眼神和手势选片，享受 HDR 柔光与 3D 蓝光原盘。',
      primaryCtaDownload: '下载 APK',
      primaryCtaGuide: '安装指南',
      secondaryCtaExplore: '探索特性',
      soundtrack: '宣传片配乐',
      stageAlt: 'PureVideo 宣传片，展示空间片库、真机柔光、3D 蓝光原盘和 B 站双翼',
    },
    library: {
      title: '从选片到开播',
      subtitle: '连接 Emby 或 Jellyfin，浏览海报、查看评分，选好版本就能看。',
      enlarge: '查看大图',
      views: [
        { screen: 'home', label: '片库首页', alt: 'Emby 片库首页，包含分类导航、精选影片与最近添加的海报、片名、年份和评分' },
        { screen: 'detail', label: '影片详情', alt: '影片简介、音画格式，以及 3D MVC 原盘与 4K HDR10 版本选择' },
        { screen: 'cast', label: '演职员', alt: '电影演职员、角色与相似影片推荐' },
        { screen: 'series', label: '多季选集', alt: '播放时在左侧面板切换季和集，底部控制播放进度' },
      ],
    },
    hdr: {
      title: 'HDR，明暗有层次',
      subtitle: '从夜空的暗部到火光的亮处，细节依然清晰。银幕边缘的柔光随画面变换。',
      videoLabel: 'PureVideo 10-bit 原生 HDR 羽化柔光与纯黑影院实录',
      stripItems: ['10-bit 原生直通', '杜比视界 P8.1', '纯黑影院可显示双手'],
    },
    mvc3d: {
      title: '3D 蓝光原盘',
      subtitle: '直接播放蓝光 ISO 文件，无需提前转码。',
      points: [
        '左右眼各有独立的 1080p 画面',
        '自动裁去宽银幕电影的黑边',
        '自由调节立体深度',
      ],
      imageAlt: '3D 蓝光原盘 2.40:1 自动去黑边与 3D 专属设置面板',
    },
    wings: {
      title: '弹幕和评论，分列两侧',
      subtitle: '在 B 站看视频，左侧看弹幕，右侧读评论，画面留在正中。',
      mainAlt: 'B 站机械表机芯视频，两侧分别显示弹幕与评论',
      offlineAlt: '已缓存的影片、存储空间与离线播放按钮',
      offlineTag: '提前缓存，离线也能看',
      sourcesAlt: '统一添加 Emby、Jellyfin、SMB、WebDAV、B 站与本机来源',
      sourcesTag: 'Emby · Jellyfin · SMB · WebDAV · B 站 · 本机',
    },
    specs: {
      title: '规格一览',
      quadrants: [
        {
          title: '画质与光学',
          lines: [
            '4K 60fps · HDR10 · HLG · HDR Vivid · 杜比视界 P8.1',
            '10-bit 原生直通 · 边缘羽化 · 动态柔光 · 纯黑影院',
          ],
        },
        {
          title: '3D 与音频',
          lines: [
            '3D 蓝光 MVC 原盘 ISO · FSBS / HSBS / FOU / HOU',
            'DTS-HD MA · TrueHD · EAC-3 · AC-3 · PICO 空间音频',
          ],
        },
        {
          title: '字幕与片库',
          lines: [
            'ASS / SSA 特效字幕 · PGS · SRT · VTT',
            'Emby · Jellyfin · SMB · WebDAV · 哔哩哔哩 · 本机',
          ],
        },
        {
          title: '离线与系统',
          lines: [
            'Emby / Jellyfin / SMB / WebDAV 断点离线缓存',
            'PICO Space Pro · PICO OS 6.3+ · Android API 35 (arm64-v8a)',
          ],
        },
      ],
      deepSummary: '查看详细规格',
      deepRows: [
        {
          key: 'HDR 与色彩链路',
          value:
            '原生 10-bit HDR 输出 · P010 (BT2020_PQ / HLG) · 特效态 GLES 3.0 RGBA16F + SCRGB_LINEAR · BT.2390-10 · 杜比视界 P7 回落 HDR10 基础层',
        },
        {
          key: '3D 原盘引擎',
          value:
            'SSIF / 双 M2TS 直读 · 多线程 NEON edge264-mvc · 3840×1080 真双眼全宽 SBS · ±15% 视差',
        },
        {
          key: '纯黑与空间音频',
          value:
            '单 Stage 双球面零闪穹顶（手部透视开关）· DtsHdFramer · OBJECT / AMBIENT 头部追踪',
        },
        {
          key: '字幕与传输',
          value:
            '原生 libpureass.so (libass 0.17.3 + HarfBuzz + FriBidi + FreeType + MKV 内嵌字体) · 4 路并行 SMB 3.1.1',
        },
        {
          key: '打包与安全',
          value:
            '全量 16 KiB 页面对齐 · APK Signature Scheme v3 · Android Keystore AES-GCM 本地凭据加密',
        },
      ],
    },
    download: {
      title: '下载与安装',
      subtitle: '可在头显上直接安装 APK，也可以通过电脑使用 ADB 安装。',
      releaseCardTitle: '当前发行版',
      fieldVersion: '版本',
      fieldDate: '发布日期',
      fieldSystem: '运行环境',
      fieldPackage: '包名',
      fieldSize: '体积',
      fieldSha: 'SHA-256',
      btnDirectDownload: '下载 APK',
      btnDownloadComing: '即将开放直链下载',
      btnReleases: '历史版本',
      btnSource: 'GitHub 源码',
      btnChangelog: '更新日志',
      btnFeedback: '问题反馈',
      btnCommunity: '交流社区',
      installGuideHint: '支持将 APK 传输至头显直接安装，或通过 ADB 命令行快速部署。',
      installTitle: '安装方式',
      methodHeadsetTitle: '头显直接安装',
      methodHeadsetSteps: [
        '将 PureVideo APK 传输或下载至头显「下载」目录。',
        '打开「文件管理」轻捏安装，完成后在桌面启动即可。',
      ],
      methodAdbTitle: 'ADB 命令行部署',
      adbBadge: 'ADB 命令行',
      copyCmd: '复制命令',
      copiedCmd: '已复制',
    },
    footer: {
      tagline: '为 PICO Space Pro 打造的纯净原生播放器。',
      creditsTitle: '开源致谢',
      copyright: 'PureVideo',
      sourceLink: 'GitHub 源码',
      privacyNote: '凭据仅本地硬件加密存储，绝不上传私有片库信息。',
    },
  },
  en: {
    meta: {
      title: 'PureVideo — Native Cinema Player for PICO Space Pro',
      description:
        'Native eye & hand control, direct Emby & Jellyfin libraries, 10-bit HDR ambient glow, Pure Black Cinema, full-resolution 3D Blu-ray ISO, dual wings, and offline caching.',
    },
    nav: {
      library: 'Library',
      hdr: 'Display',
      mvc3d: '3D Blu-ray',
      wings: 'Dual Wings',
      specs: 'Specs',
      ctaDownload: 'Download APK',
      ctaInstall: 'Install',
      githubLabel: 'GitHub Source',
      langToggleLabel: 'Switch language',
      skipToContent: 'Skip to content',
    },
    hero: {
      headlineLine1: 'Pure Playback',
      headlineLine2: 'True to Every Frame',
      subhead:
        'Choose a movie with your eyes and hands on PICO Space Pro. Enjoy HDR ambient light and full-resolution 3D Blu-ray.',
      primaryCtaDownload: 'Download APK',
      primaryCtaGuide: 'Install Guide',
      secondaryCtaExplore: 'Explore',
      soundtrack: 'Soundtrack',
      stageAlt: 'PureVideo launch film featuring the spatial library, ambient glow, Blu-ray 3D and Bilibili side panels',
    },
    library: {
      title: 'From browsing to playback',
      subtitle: 'Connect Emby or Jellyfin to browse posters, check ratings and pick a version to play.',
      enlarge: 'View full size',
      views: [
        { screen: 'home', label: 'Library', alt: 'Emby library with categories, featured titles, posters, release years and ratings' },
        { screen: 'detail', label: 'Details', alt: 'Movie synopsis, audio and video formats, and a choice of 3D MVC or 4K HDR10' },
        { screen: 'cast', label: 'Cast', alt: 'Cast, crew, character names and similar titles' },
        { screen: 'series', label: 'Episodes', alt: 'Season and episode picker beside the screen and playback controls below' },
      ],
    },
    hdr: {
      title: 'HDR detail from shadow to light',
      subtitle:
        'See detail in dark skies and bright flames as the soft glow around the screen follows the scene.',
      videoLabel: 'PureVideo 10-bit native HDR edge feathering and living glow in Pure Black Cinema',
      stripItems: ['10-bit Native Passthrough', 'Dolby Vision P8.1', 'Hand Passthrough in Pure Black'],
    },
    mvc3d: {
      title: '3D Blu-ray',
      subtitle:
        'Play Blu-ray ISO files directly, without transcoding.',
      points: [
        'A separate 1080p image for each eye',
        'Automatic black bar removal',
        'Adjustable 3D depth',
      ],
      imageAlt: '3D Blu-ray ISO playback with 2.40:1 auto-crop and dedicated 3D settings drawer',
    },
    wings: {
      title: 'Comments on either side',
      subtitle:
        'On Bilibili, danmaku scrolls on the left and comments sit on the right, leaving the video in the center.',
      mainAlt: 'Bilibili spatial trio with center giant screen, left danmaku wing, and right native comments',
      offlineAlt: 'Downloaded movies, storage use and offline playback controls',
      offlineTag: 'Download now, watch offline',
      sourcesAlt: 'Unified sources for Emby, Jellyfin, SMB, WebDAV, Bilibili, and Local',
      sourcesTag: 'Emby · Jellyfin · SMB · WebDAV · Bilibili · Local',
    },
    specs: {
      title: 'At a Glance',
      quadrants: [
        {
          title: 'Video & Optics',
          lines: [
            '4K 60fps · HDR10 · HLG · HDR Vivid · Dolby Vision P8.1',
            'Native 10-bit · Edge Feathering · Dynamic Glow · Pure Black',
          ],
        },
        {
          title: '3D & Audio',
          lines: [
            '3D Blu-ray MVC ISO · FSBS / HSBS / FOU / HOU',
            'DTS-HD MA · TrueHD · EAC-3 · AC-3 · PICO Spatial Audio',
          ],
        },
        {
          title: 'Subtitles & Sources',
          lines: [
            'ASS / SSA Styled Subtitles · PGS · SRT · VTT',
            'Emby · Jellyfin · SMB · WebDAV · Bilibili · Local',
          ],
        },
        {
          title: 'Offline & System',
          lines: [
            'Resumable Emby / Jellyfin / SMB / WebDAV Offline Cache',
            'PICO Space Pro · PICO OS 6.3+ · Android API 35 (arm64-v8a)',
          ],
        },
      ],
      deepSummary: 'View detailed specifications',
      deepRows: [
        {
          key: 'HDR & Color Path',
          value:
            'Native 10-bit HDR output · P010 (BT2020_PQ / HLG) · GLES 3.0 RGBA16F + SCRGB_LINEAR · BT.2390-10 · DV P7 falls back to HDR10 base',
        },
        {
          key: '3D MVC Engine',
          value:
            'Direct SSIF / dual M2TS · Multi-threaded NEON edge264-mvc · 3840×1080 Full SBS · ±15% parallax',
        },
        {
          key: 'Pure Black & Audio',
          value:
            'Single-stage dual-sphere dome (hand passthrough) · DtsHdFramer · OBJECT / AMBIENT head-tracking',
        },
        {
          key: 'Subtitles & LAN',
          value:
            'Native libpureass.so (libass 0.17.3 + HarfBuzz + FriBidi + FreeType + MKV fonts) · 4-way SMB 3.1.1',
        },
        {
          key: 'Packaging & Vault',
          value:
            'Full 16 KiB page alignment · APK Signature Scheme v3 · Android Keystore AES-GCM local vault',
        },
      ],
    },
    download: {
      title: 'Download & Install',
      subtitle: 'Self-contained single APK. Install directly on headset or deploy via ADB.',
      releaseCardTitle: 'Current Release',
      fieldVersion: 'Version',
      fieldDate: 'Release Date',
      fieldSystem: 'Requirements',
      fieldPackage: 'Package ID',
      fieldSize: 'Size',
      fieldSha: 'SHA-256',
      btnDirectDownload: 'Download APK',
      btnDownloadComing: 'Direct Download Coming Soon',
      btnReleases: 'Releases',
      btnSource: 'Source Code',
      btnChangelog: 'Changelog',
      btnFeedback: 'Feedback',
      btnCommunity: 'Community',
      installGuideHint: 'Install directly on your headset or deploy via ADB command line.',
      installTitle: 'Install',
      methodHeadsetTitle: 'Direct on Headset',
      methodHeadsetSteps: [
        'Download or transfer the PureVideo APK to the headset Downloads folder.',
        'Open Files, pinch to install, and launch PureVideo from your dock.',
      ],
      methodAdbTitle: 'ADB Command Line',
      adbBadge: 'ADB Shell',
      copyCmd: 'Copy',
      copiedCmd: 'Copied',
    },
    footer: {
      tagline: 'Pure spatial cinema for PICO Space Pro.',
      creditsTitle: 'Open-Source Acknowledgements',
      copyright: 'PureVideo',
      sourceLink: 'GitHub Source',
      privacyNote: 'Credentials stay locally encrypted via Android Keystore AES-GCM.',
    },
  },
};

export interface OpenSourceCredit {
  readonly name: string;
  readonly license: string;
  readonly url: string;
}

export const OPEN_SOURCE_CREDITS: readonly OpenSourceCredit[] = [
  { name: 'edge264-mvc', license: 'BSD-3-Clause', url: 'https://github.com/jens-duttke/edge264-mvc' },
  { name: 'AndroidX Media3', license: 'Apache-2.0', url: 'https://github.com/androidx/media' },
  { name: 'FFmpeg', license: 'LGPL / GPL', url: 'https://ffmpeg.org/' },
  { name: 'libbluray', license: 'LGPL-2.1', url: 'https://www.videolan.org/developers/libbluray.html' },
  { name: 'libass', license: 'ISC', url: 'https://github.com/libass/libass' },
  { name: 'SMBJ', license: 'Apache-2.0', url: 'https://github.com/hierynomus/smbj' },
  { name: 'PiliPlus', license: 'GPL-3.0', url: 'https://github.com/bggRGjQaUbCoE/PiliPlus' },
];
