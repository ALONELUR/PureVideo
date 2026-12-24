import './styles/main.css';
import { SITE_CONFIG, hasLink } from './config/site';
import {
  OPEN_SOURCE_CREDITS,
  TRANSLATIONS,
  type CopyDict,
  type Lang,
} from './i18n/translations';
import {
  SVG_ARROW_DOWN,
  SVG_CHECK,
  SVG_COPY,
  SVG_DOWNLOAD,
  SVG_EXTERNAL,
  SVG_GITHUB,
} from './components/icons';
import {
  copyToClipboard,
  initGlassGazeHighlights,
  initHeroIconParallax,
  initShowcaseVideos,
  initMvc3dTilt,
  initNavScrollSpy,
  initScrollReveals,
  initSpatialAmbientEngine,
  type CleanupFn,
} from './utils/interactions';

const LANG_STORAGE_KEY = 'purevideo.site.lang';

function getInitialLang(): Lang {
  try {
    const params = new URLSearchParams(window.location.search);
    const q = params.get('lang');
    if (q === 'en' || q === 'zh') return q;
    const saved = window.localStorage.getItem(LANG_STORAGE_KEY);
    if (saved === 'en' || saved === 'zh') return saved;
  } catch {
    // Ignore storage restrictions
  }
  return 'zh';
}

function saveLang(lang: Lang): void {
  try {
    window.localStorage.setItem(LANG_STORAGE_KEY, lang);
  } catch {
    // Ignore storage restrictions
  }
}

function escapeHtml(str: string): string {
  return str
    .replaceAll('&', '&amp;')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;')
    .replaceAll('"', '&quot;')
    .replaceAll("'", '&#39;');
}

function renderLangToggleButton(lang: Lang, ariaLabel: string): string {
  return `
    <button
      type="button"
      class="lang-switch"
      data-lang-toggle
      aria-label="${escapeHtml(ariaLabel)}"
    >
      <span class="${lang === 'zh' ? 'is-current' : ''}">中</span>
      <span class="lang-sep">/</span>
      <span class="${lang === 'en' ? 'is-current' : ''}">EN</span>
    </button>
  `;
}

function renderPage(lang: Lang): string {
  const t: CopyDict = TRANSLATIONS[lang];
  const cfg = SITE_CONFIG;

  const hasDirectDownload = hasLink(cfg.links.downloadUrl);
  const hasReleases = hasLink(cfg.links.githubReleasesUrl);
  const hasRepo = hasLink(cfg.links.githubRepoUrl);
  const hasChangelog = hasLink(cfg.links.changelogUrl);
  const hasCommunity = hasLink(cfg.links.communityUrl);
  const hasFeedback = hasLink(cfg.links.feedbackUrl);

  const adbCommand = `adb install -r ${cfg.apkFileName}\nadb shell monkey -p ${cfg.packageName} -c android.intent.category.LAUNCHER 1`;

  const heroPrimaryBtn = hasDirectDownload
    ? `<a class="btn btn-primary" href="${escapeHtml(cfg.links.downloadUrl)}" target="_blank" rel="noopener noreferrer">${SVG_DOWNLOAD}<span>${escapeHtml(t.hero.primaryCtaDownload)} ${escapeHtml(cfg.version)}</span></a>`
    : `<a class="btn btn-primary" href="#download">${SVG_ARROW_DOWN}<span>${escapeHtml(t.hero.primaryCtaGuide)}</span></a>`;

  const heroSecondaryBtn = `<a class="btn btn-secondary glass-gaze" href="#library"><span>${escapeHtml(t.hero.secondaryCtaExplore)}</span></a>`;

  const navCtaHref = hasDirectDownload ? cfg.links.downloadUrl : '#download';
  const navCtaAttrs = hasDirectDownload ? 'target="_blank" rel="noopener noreferrer"' : '';
  const navCtaText = hasDirectDownload ? t.nav.ctaDownload : t.nav.ctaInstall;

  const secondaryLinksHtml: string[] = [];
  if (hasRepo) {
    secondaryLinksHtml.push(
      `<a class="btn btn-subtle glass-gaze" href="${escapeHtml(cfg.links.githubRepoUrl)}" target="_blank" rel="noopener noreferrer">${SVG_GITHUB}<span>${escapeHtml(t.download.btnSource)}</span>${SVG_EXTERNAL}</a>`,
    );
  }
  if (hasReleases) {
    secondaryLinksHtml.push(
      `<a class="btn btn-subtle glass-gaze" href="${escapeHtml(cfg.links.githubReleasesUrl)}" target="_blank" rel="noopener noreferrer"><span>${escapeHtml(t.download.btnReleases)}</span>${SVG_EXTERNAL}</a>`,
    );
  }
  if (hasChangelog) {
    secondaryLinksHtml.push(
      `<a class="btn btn-subtle glass-gaze" href="${escapeHtml(cfg.links.changelogUrl)}" target="_blank" rel="noopener noreferrer"><span>${escapeHtml(t.download.btnChangelog)}</span>${SVG_EXTERNAL}</a>`,
    );
  }
  if (hasCommunity) {
    secondaryLinksHtml.push(
      `<a class="btn btn-subtle glass-gaze" href="${escapeHtml(cfg.links.communityUrl)}" target="_blank" rel="noopener noreferrer"><span>${escapeHtml(t.download.btnCommunity)}</span>${SVG_EXTERNAL}</a>`,
    );
  }
  if (hasFeedback) {
    secondaryLinksHtml.push(
      `<a class="btn btn-subtle glass-gaze" href="${escapeHtml(cfg.links.feedbackUrl)}" target="_blank" rel="noopener noreferrer"><span>${escapeHtml(t.download.btnFeedback)}</span>${SVG_EXTERNAL}</a>`,
    );
  }

  return `
    <!-- FIXED FULL-PAGE SPATIAL AMBIENT LIGHTING ENGINE -->
    <div class="spatial-ambient-canvas" data-ambient-canvas data-ambient-scene="hero" aria-hidden="true">
      <div class="ambient-orb ambient-orb-hero"></div>
      <div class="ambient-orb ambient-orb-library"></div>
      <div class="ambient-orb ambient-orb-mvc3d"></div>
      <div class="ambient-orb ambient-orb-wings"></div>
    </div>

    <a class="skip-link" href="#main-content">${escapeHtml(t.nav.skipToContent)}</a>

    <header class="site-header">
      <div class="nav-shell">
        <a class="nav-island nav-brand" href="#top" aria-label="${escapeHtml(cfg.appName)}">
          <img
            class="nav-brand-icon"
            src="./assets/icon/purevideo-icon.webp"
            alt="${escapeHtml(cfg.appName)}"
            width="34"
            height="34"
          />
          <span class="nav-brand-name">${escapeHtml(cfg.appName)}</span>
        </a>

        <nav class="nav-island nav-center" aria-label="Primary">
          <a class="nav-link" data-nav-link href="#library">${escapeHtml(t.nav.library)}</a>
          <a class="nav-link" data-nav-link href="#hdr">${escapeHtml(t.nav.hdr)}</a>
          <a class="nav-link" data-nav-link href="#mvc3d">${escapeHtml(t.nav.mvc3d)}</a>
          <a class="nav-link" data-nav-link href="#wings">${escapeHtml(t.nav.wings)}</a>
          <a class="nav-link" data-nav-link href="#specs">${escapeHtml(t.nav.specs)}</a>
        </nav>

        <div class="nav-island nav-actions">
          ${
            hasRepo
              ? `<a class="nav-icon-link" href="${escapeHtml(cfg.links.githubRepoUrl)}" target="_blank" rel="noopener noreferrer" aria-label="${escapeHtml(t.nav.githubLabel)}" title="${escapeHtml(t.nav.githubLabel)}">${SVG_GITHUB}</a>`
              : ''
          }
          ${renderLangToggleButton(lang, t.nav.langToggleLabel)}
          <a class="nav-cta" href="${escapeHtml(navCtaHref)}" ${navCtaAttrs}>
            <span>${escapeHtml(navCtaText)}</span>
          </a>
        </div>
      </div>
    </header>

    <main id="main-content" class="page-main">
      <!-- HERO: RADICAL MINIMALISM + ABOVE-THE-FOLD GIANT SPATIAL SCREEN -->
      <section class="hero" id="top" data-scene="hero">
        <div class="container">
          <div class="hero-top">
            <div class="hero-icon-wrap" data-reveal>
              <div class="hero-icon-stage" data-icon-stage aria-label="${escapeHtml(cfg.appName)}">
                <img
                  class="icon-layer icon-layer-base"
                  data-icon-layer="base"
                  src="./assets/icon/ObsidianBase.webp"
                  alt=""
                  width="108"
                  height="108"
                />
                <img
                  class="icon-layer icon-layer-smoked"
                  data-icon-layer="smoked"
                  src="./assets/icon/SmokedPrism.webp"
                  alt=""
                  width="108"
                  height="108"
                />
                <img
                  class="icon-layer icon-layer-platinum"
                  data-icon-layer="platinum"
                  src="./assets/icon/PlatinumPrism.webp"
                  alt="${escapeHtml(cfg.appName)}"
                  width="108"
                  height="108"
                />
                <span class="icon-glare" data-icon-glare aria-hidden="true"></span>
              </div>
            </div>

            <h1 class="hero-title" data-reveal="delay-1">
              <span class="hero-title-primary">${escapeHtml(t.hero.headlineLine1)}</span>
              <span class="hero-title-secondary">${escapeHtml(t.hero.headlineLine2)}</span>
            </h1>

            <p class="hero-subhead" data-reveal="delay-2">${escapeHtml(t.hero.subhead)}</p>

            <div class="hero-actions" data-reveal="delay-2">
              ${heroPrimaryBtn}
              ${heroSecondaryBtn}
            </div>
          </div>

          <div class="hero-stage-wrap">
            <div class="hero-stage-shell">
              <div class="hero-stage-glow" data-unfold-glow aria-hidden="true"></div>
              <div class="hero-stage-canvas" data-hero-stage>
                ${
                  hasLink(cfg.videos.heroPromoMp4)
                    ? `<video
                  class="hero-stage-video"
                  data-hero-video
                  data-video-src="${escapeHtml(cfg.videos.heroPromoMp4)}"
                  muted
                  loop
                  playsinline
                  preload="none"
                  aria-label="${escapeHtml(t.hero.stageAlt)}"
                ></video>
                <img class="hero-stage-cover" src="${escapeHtml(cfg.videos.heroPromoPoster)}"
                  width="1920" height="1080" alt="" fetchpriority="high" />
                <button type="button" class="showcase-play" hidden aria-label="${lang === 'zh' ? '播放宣传片' : 'Play promo'}"></button>
                <button type="button" class="hero-sound" hidden aria-pressed="false"
                  data-soundtrack
                  aria-label="${escapeHtml(t.hero.soundtrack)}" title="${escapeHtml(t.hero.soundtrack)}">
                  <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor"
                    stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
                    <path d="M3 9h4l5-4v14l-5-4H3z"/>
                    <path class="sound-off" d="m16 10 5 5m0-5-5 5"/>
                    <path class="sound-on" d="M16 8q4 4 0 8m3-11q7 7 0 14"/>
                  </svg>
                </button>`
                    : `<img
                  src="${escapeHtml(cfg.videos.heroPromoPoster)}"
                  alt="${escapeHtml(t.library.views[0].alt)}"
                  width="1920"
                  height="1080"
                  loading="eager"
                  decoding="async"
                />`
                }
              </div>
            </div>
          </div>
        </div>
      </section>

      <!-- SCENE 1: LIBRARY -->
      <section class="cinema-section library-section" id="library" data-scene="library">
        <div class="container">
          <div class="editorial-header" data-reveal>
            <h2 class="section-title-lg">${escapeHtml(t.library.title)}</h2>
            <p class="section-subtitle-left">${escapeHtml(t.library.subtitle)}</p>
          </div>

          <div class="library-gallery" role="radiogroup" aria-label="${escapeHtml(t.nav.library)}" data-reveal="delay-1">
            ${t.library.views.map(({ screen, label, alt }, index) => {
              const src = `./assets/screens/library-${screen}.webp`;
              return `
                <input type="radio" id="view-${screen}" name="library-view" ${index === 0 ? 'checked' : ''} />
                <label for="view-${screen}">${escapeHtml(label)}</label>
                <a class="library-frame" href="${src}" target="_blank" rel="noopener"
                   aria-label="${escapeHtml(label)} · ${escapeHtml(t.library.enlarge)}">
                  <img src="${src}" alt="${escapeHtml(alt)}" width="1920" height="1080" decoding="async" loading="lazy" />
                  <span>${escapeHtml(t.library.enlarge)} ↗</span>
                </a>`;
            }).join('')}
          </div>
        </div>
      </section>

      <!-- SCENE 2: NATIVE HDR & PURE BLACK CINEMA — FULL-WIDTH BORDERLESS VIDEO THEATER -->
      <section class="cinema-section hdr-theater-section" id="hdr" data-scene="hdr">
        <div class="container">
          <div class="theater-header" data-reveal>
            <h2 class="section-title-lg">${escapeHtml(t.hdr.title)}</h2>
            <p class="section-subtitle">${escapeHtml(t.hdr.subtitle)}</p>
          </div>
        </div>

        <div class="video-theater-bleed" data-reveal="delay-1">
          <div class="video-theater-stage">
            <video
              class="photon-real-video"
              data-video-src="${escapeHtml(cfg.videos.photonGlowMp4)}"
              poster="${escapeHtml(cfg.videos.photonGlowPoster)}"
              muted
              loop
              playsinline
              preload="none"
              aria-label="${escapeHtml(t.hdr.videoLabel)}"
            ></video>
            <button type="button" class="showcase-play" hidden aria-label="${lang === 'zh' ? '播放柔光演示' : 'Play glow demo'}"></button>
          </div>
        </div>

        <div class="container">
          <div class="hdr-whisper-strip" data-reveal="delay-2">
            ${t.hdr.stripItems
              .map(
                (item, idx) =>
                  `${idx > 0 ? '<span class="hdr-whisper-dot" aria-hidden="true">·</span>' : ''}<span class="hdr-whisper-item">${escapeHtml(item)}</span>`,
              )
              .join('')}
          </div>
        </div>
      </section>

      <!-- SCENE 3: FULL-RES 3D BLU-RAY — 42/58 STAGGERED CINEMA SPLIT -->
      <section class="cinema-section mvc3d-section" id="mvc3d" data-scene="mvc3d">
        <div class="container">
          <div class="mvc-split-grid">
            <div class="mvc-split-copy" data-reveal>
              <h2 class="section-title-lg">${escapeHtml(t.mvc3d.title)}</h2>
              <p class="mvc-split-subtitle">${escapeHtml(t.mvc3d.subtitle)}</p>

              <ul class="mvc-accent-list">
                ${t.mvc3d.points
                  .map(
                    (point) => `
                  <li class="mvc-accent-item">${escapeHtml(point)}</li>
                `,
                  )
                  .join('')}
              </ul>
            </div>

            <div class="mvc-split-visual" data-reveal="delay-1">
              <div class="mvc-blue-aura" data-mvc-aura aria-hidden="true"></div>
              <div class="mvc-floating-shot" data-mvc-tilt>
                <img
                  src="./assets/screens/mvc-3d-drawer.webp"
                  alt="${escapeHtml(t.mvc3d.imageAlt)}"
                  width="1920"
                  height="1080"
                  loading="lazy"
                  decoding="async"
                />
              </div>
            </div>
          </div>
        </div>
      </section>

      <!-- SCENE 4: DUAL WINGS & UNIFIED ECOSYSTEM — FULL-WIDTH TRIPTYCH + 50/50 PAIR -->
      <section class="cinema-section wings-section" id="wings" data-scene="wings">
        <div class="container">
          <div class="theater-header" data-reveal>
            <h2 class="section-title-lg">${escapeHtml(t.wings.title)}</h2>
            <p class="section-subtitle">${escapeHtml(t.wings.subtitle)}</p>
          </div>

          <div class="wings-triptych-shot" data-reveal="delay-1">
            <img
              src="./assets/screens/bili-dual-wings.webp"
              alt="${escapeHtml(t.wings.mainAlt)}"
              width="1920"
              height="1080"
              loading="lazy"
              decoding="async"
            />
          </div>

          <div class="wings-duo-grid" data-reveal="delay-2">
            <div class="wings-duo-shot">
              <img
                src="./assets/screens/offline-cache.webp"
                alt="${escapeHtml(t.wings.offlineAlt)}"
                width="1920"
                height="1080"
                loading="lazy"
                decoding="async"
              />
              <span class="shot-bottom-tag">${escapeHtml(t.wings.offlineTag)}</span>
            </div>

            <div class="wings-duo-shot">
              <img
                src="./assets/screens/all-sources.webp"
                alt="${escapeHtml(t.wings.sourcesAlt)}"
                width="1920"
                height="1080"
                loading="lazy"
                decoding="async"
              />
              <span class="shot-bottom-tag">${escapeHtml(t.wings.sourcesTag)}</span>
            </div>
          </div>
        </div>
      </section>

      <!-- CONCISE 2×2 SPECIFICATIONS + COLLAPSIBLE DEEP PARAMETERS -->
      <section class="specs-section" id="specs" data-scene="calm">
        <div class="container">
          <div class="section-intro is-compact" data-reveal>
            <h2 class="section-title">${escapeHtml(t.specs.title)}</h2>
          </div>

          <div class="specs-quad-grid" data-reveal>
            ${t.specs.quadrants
              .map(
                (quad) => `
              <div class="spec-quad-cell">
                <h3 class="spec-quad-title">${escapeHtml(quad.title)}</h3>
                ${quad.lines
                  .map((line) => `<p class="spec-quad-line">${escapeHtml(line)}</p>`)
                  .join('')}
              </div>
            `,
              )
              .join('')}
          </div>

          <details class="tech-details" data-reveal>
            <summary class="tech-details-summary">
              <span>${escapeHtml(t.specs.deepSummary)}</span>
              <span class="tech-details-plus" aria-hidden="true">+</span>
            </summary>
            <div class="tech-details-body">
              ${t.specs.deepRows
                .map(
                  (row) => `
                <div class="spec-row">
                  <div class="spec-key">${escapeHtml(row.key)}</div>
                  <div class="spec-val">${escapeHtml(row.value)}</div>
                </div>
              `,
                )
                .join('')}
            </div>
          </details>
        </div>
      </section>

      <!-- DOWNLOAD & INSTALLATION -->
      <section class="download-section" id="download" data-scene="calm">
        <div class="container">
          <div class="section-intro" data-reveal>
            <h2 class="section-title">${escapeHtml(t.download.title)}</h2>
            <p class="section-subtitle">${escapeHtml(t.download.subtitle)}</p>
          </div>

          <div class="download-grid">
            <div class="smoked-card release-card glass-gaze" data-reveal>
              <h3 class="card-heading">${escapeHtml(t.download.releaseCardTitle)}</h3>

              <div class="release-meta">
                <div class="release-row">
                  <span class="release-label">${escapeHtml(t.download.fieldVersion)}</span>
                  <span class="release-value is-mono">${escapeHtml(cfg.version)} (${cfg.versionCode})</span>
                </div>
                <div class="release-row">
                  <span class="release-label">${escapeHtml(t.download.fieldDate)}</span>
                  <span class="release-value is-mono">${escapeHtml(cfg.releaseDate)}</span>
                </div>
                <div class="release-row">
                  <span class="release-label">${escapeHtml(t.download.fieldSystem)}</span>
                  <span class="release-value">${escapeHtml(cfg.minRequirement[lang])}</span>
                </div>
                <div class="release-row">
                  <span class="release-label">${escapeHtml(t.download.fieldPackage)}</span>
                  <span class="release-value is-mono">${escapeHtml(cfg.packageName)}</span>
                </div>
                <div class="release-row">
                  <span class="release-label">${escapeHtml(t.download.fieldSize)}</span>
                  <span class="release-value is-mono">${escapeHtml(cfg.apkSize)}</span>
                </div>
                <div class="release-row">
                  <span class="release-label">${escapeHtml(t.download.fieldSha)}</span>
                  <span class="release-value is-mono is-sha">${escapeHtml(cfg.apkSha256)}</span>
                </div>
              </div>

              <div class="release-actions">
                <div class="release-primary-row">
                  ${
                    hasDirectDownload
                      ? `<a class="btn btn-primary" href="${escapeHtml(cfg.links.downloadUrl)}" target="_blank" rel="noopener noreferrer">${SVG_DOWNLOAD}<span>${escapeHtml(t.download.btnDirectDownload)}</span></a>`
                      : `<div class="download-coming-pill" role="status">${SVG_DOWNLOAD}<span>${escapeHtml(t.download.btnDownloadComing)}</span></div>`
                  }
                </div>
                ${
                  secondaryLinksHtml.length > 0
                    ? `<div class="release-links-row">${secondaryLinksHtml.join('')}</div>`
                    : ''
                }
                ${
                  !hasDirectDownload
                    ? `<p class="install-guide-hint">${escapeHtml(t.download.installGuideHint)}</p>`
                    : ''
                }
              </div>
            </div>

            <div class="smoked-card install-card glass-gaze" data-reveal="delay-1">
              <h3 class="card-heading">${escapeHtml(t.download.installTitle)}</h3>

              <div class="install-block">
                <h4 class="install-subhead">${escapeHtml(t.download.methodHeadsetTitle)}</h4>
                <ol class="install-steps">
                  ${t.download.methodHeadsetSteps
                    .map(
                      (step, idx) => `
                    <li class="install-step">
                      <span class="step-badge">${idx + 1}</span>
                      <span>${escapeHtml(step)}</span>
                    </li>
                  `,
                    )
                    .join('')}
                </ol>
              </div>

              <div class="install-block">
                <h4 class="install-subhead">${escapeHtml(t.download.methodAdbTitle)}</h4>
                <div class="code-card">
                  <div class="code-card-head">
                    <span class="code-card-lang">${escapeHtml(t.download.adbBadge)}</span>
                    <button
                      type="button"
                      class="copy-btn"
                      data-copy-adb
                      data-copy-text="${escapeHtml(adbCommand)}"
                    >
                      <span class="copy-icon">${SVG_COPY}</span>
                      <span class="copy-label">${escapeHtml(t.download.copyCmd)}</span>
                    </button>
                  </div>
                  <pre class="code-pre"><code>${escapeHtml(adbCommand)}</code></pre>
                </div>
              </div>
            </div>
          </div>
        </div>
      </section>
    </main>

    <!-- MINIMALIST OPEN-SOURCE ACKNOWLEDGEMENTS FOOTER -->
    <footer class="site-footer">
      <div class="container">
        <div class="footer-top">
          <div>
            <div class="footer-brand-row">
              <img
                class="footer-icon"
                src="./assets/icon/purevideo-icon.webp"
                alt="${escapeHtml(cfg.appName)}"
                width="36"
                height="36"
                loading="lazy"
              />
              <span class="footer-brand-name">${escapeHtml(cfg.appName)}</span>
            </div>
            <p class="footer-tagline">${escapeHtml(t.footer.tagline)}</p>
            <p class="footer-privacy">${escapeHtml(t.footer.privacyNote)}</p>
          </div>

          <div>
            <h3 class="credits-title">${escapeHtml(t.footer.creditsTitle)}</h3>
            <div class="credits-list">
              ${OPEN_SOURCE_CREDITS.map(
                (credit) => `
                <a
                  class="credit-pill"
                  href="${escapeHtml(credit.url)}"
                  target="_blank"
                  rel="noopener noreferrer"
                >
                  <span>${escapeHtml(credit.name)}</span>
                  <span class="credit-license">${escapeHtml(credit.license)}</span>
                </a>
              `,
              ).join('')}
            </div>
          </div>
        </div>

        <div class="footer-bottom">
          <div class="footer-bottom-left">
            <span>${escapeHtml(t.footer.copyright)} · ${escapeHtml(cfg.version)}</span>
            ${
              hasRepo
                ? `<span class="footer-bottom-sep" aria-hidden="true">·</span><a class="footer-source-link" href="${escapeHtml(cfg.links.githubRepoUrl)}" target="_blank" rel="noopener noreferrer">${SVG_GITHUB}<span>${escapeHtml(t.footer.sourceLink)}</span><span class="credit-license">GPL-3.0</span></a>`
                : ''
            }
          </div>
          ${renderLangToggleButton(lang, t.nav.langToggleLabel)}
        </div>
      </div>
    </footer>
  `;
}

class PureVideoSiteApp {
  private lang: Lang;
  private cleanups: CleanupFn[] = [];
  private root: HTMLElement;

  constructor(root: HTMLElement) {
    this.root = root;
    this.lang = getInitialLang();
    this.mount();
  }

  private updateDocumentMeta(): void {
    const meta = TRANSLATIONS[this.lang].meta;
    document.documentElement.lang = this.lang === 'zh' ? 'zh-CN' : 'en';
    document.title = meta.title;
    const descEl = document.querySelector<HTMLMetaElement>('meta[name="description"]');
    if (descEl) descEl.content = meta.description;
    const ogTitle = document.querySelector<HTMLMetaElement>('meta[property="og:title"]');
    if (ogTitle) ogTitle.content = meta.title;
    const ogDesc = document.querySelector<HTMLMetaElement>('meta[property="og:description"]');
    if (ogDesc) ogDesc.content = meta.description;
  }

  private teardown(): void {
    this.cleanups.forEach((fn) => fn());
    this.cleanups = [];
  }

  private mount(): void {
    this.teardown();
    this.updateDocumentMeta();
    this.root.innerHTML = renderPage(this.lang);

    // Language toggle buttons
    const langBtns = Array.from(this.root.querySelectorAll<HTMLButtonElement>('[data-lang-toggle]'));
    for (const btn of langBtns) {
      const handler = () => {
        this.lang = this.lang === 'zh' ? 'en' : 'zh';
        saveLang(this.lang);
        this.mount();
      };
      btn.addEventListener('click', handler);
      this.cleanups.push(() => btn.removeEventListener('click', handler));
    }

    this.cleanups.push(initShowcaseVideos());

    // Copy ADB command
    const copyBtn = this.root.querySelector<HTMLButtonElement>('[data-copy-adb]');
    if (copyBtn) {
      let timer = 0;
      const onCopy = async () => {
        const cmd = copyBtn.dataset.copyText ?? '';
        const ok = await copyToClipboard(cmd);
        if (!ok) return;
        const dict = TRANSLATIONS[this.lang].download;
        const iconEl = copyBtn.querySelector<HTMLElement>('.copy-icon');
        const labelEl = copyBtn.querySelector<HTMLElement>('.copy-label');
        copyBtn.classList.add('is-copied');
        if (iconEl) iconEl.innerHTML = SVG_CHECK;
        if (labelEl) labelEl.textContent = dict.copiedCmd;

        window.clearTimeout(timer);
        timer = window.setTimeout(() => {
          copyBtn.classList.remove('is-copied');
          if (iconEl) iconEl.innerHTML = SVG_COPY;
          if (labelEl) labelEl.textContent = dict.copyCmd;
        }, 2000);
      };
      copyBtn.addEventListener('click', onCopy);
      this.cleanups.push(() => {
        copyBtn.removeEventListener('click', onCopy);
        window.clearTimeout(timer);
      });
    }

    // Spatial motion & ambient narrative controllers
    this.cleanups.push(initSpatialAmbientEngine());
    this.cleanups.push(initHeroIconParallax());
    this.cleanups.push(initMvc3dTilt());
    this.cleanups.push(initScrollReveals());
    this.cleanups.push(initGlassGazeHighlights());
    this.cleanups.push(initNavScrollSpy());
  }
}

const appRoot = document.getElementById('app');
if (appRoot) {
  new PureVideoSiteApp(appRoot);
}
