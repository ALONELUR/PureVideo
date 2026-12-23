/**
 * PureVideo Spatial Cinema Motion & Ambient Lighting Engine
 * - 3-layer stereoscopic Hero icon parallax (strictly clipped circular specular)
 * - Scroll-driven cover reveal and muted playback
 * - Full-page spatial ambient atmosphere engine (GPU-composited 60fps, sinks to #000000 in #hdr)
 * - Pointer-driven stereoscopic micro-tilt for the 3D Blu-ray cinema frame
 * - Apple-curve scroll reveals, visionOS specular gaze & nav scroll-spy
 */

export type CleanupFn = () => void;

const REDUCED_MOTION_MQ = '(prefers-reduced-motion: reduce)';

export function prefersReducedMotion(): boolean {
  return typeof window !== 'undefined' && window.matchMedia(REDUCED_MOTION_MQ).matches;
}

/**
 * Damped 3-layer spatial parallax + strictly clipped spherical optical glass sheen
 * on the Hero icon. Zero rectangular overflow outside the circular disc.
 */
export function initHeroIconParallax(): CleanupFn {
  const stage = document.querySelector<HTMLElement>('[data-icon-stage]');
  const hero = document.querySelector<HTMLElement>('.hero');
  if (!stage || !hero) return () => {};

  const layerBase = stage.querySelector<HTMLElement>('[data-icon-layer="base"]');
  const layerSmoked = stage.querySelector<HTMLElement>('[data-icon-layer="smoked"]');
  const layerPlatinum = stage.querySelector<HTMLElement>('[data-icon-layer="platinum"]');
  const glare = stage.querySelector<HTMLElement>('[data-icon-glare]');

  if (!layerBase || !layerSmoked || !layerPlatinum) return () => {};

  const reduced = prefersReducedMotion();
  const finePointer = window.matchMedia('(hover: hover) and (pointer: fine)').matches;
  if (reduced || !finePointer) return () => {};

  let targetX = 0;
  let targetY = 0;
  let currentX = 0;
  let currentY = 0;
  let rafId = 0;
  let active = false;

  const applyTransform = (nx: number, ny: number) => {
    const rotY = nx * 15;
    const rotX = -ny * 14;
    stage.style.transform = `perspective(820px) rotateX(${rotX.toFixed(2)}deg) rotateY(${rotY.toFixed(2)}deg)`;

    layerBase.style.transform = `translate3d(${(nx * 2.2).toFixed(2)}px, ${(ny * 2.2).toFixed(2)}px, 0px)`;
    layerSmoked.style.transform = `translate3d(${(nx * 8.5).toFixed(2)}px, ${(ny * 7.4).toFixed(2)}px, 22px)`;
    layerPlatinum.style.transform = `translate3d(${(nx * 15.5).toFixed(2)}px, ${(ny * 13.0).toFixed(2)}px, 44px)`;

    if (glare) {
      const gx = 50 + nx * 34;
      const gy = 28 + ny * 32;
      glare.style.background = `radial-gradient(circle at ${gx.toFixed(1)}% ${gy.toFixed(1)}%, rgba(255,255,255,0.22) 0%, rgba(255,255,255,0.05) 36%, rgba(255,255,255,0) 68%)`;
    }
  };

  const tick = () => {
    currentX += (targetX - currentX) * 0.095;
    currentY += (targetY - currentY) * 0.095;
    applyTransform(currentX, currentY);

    if (Math.abs(targetX - currentX) > 0.001 || Math.abs(targetY - currentY) > 0.001) {
      rafId = window.requestAnimationFrame(tick);
    } else {
      active = false;
    }
  };

  const schedule = () => {
    if (!active) {
      active = true;
      rafId = window.requestAnimationFrame(tick);
    }
  };

  const onPointerMove = (e: PointerEvent) => {
    const rect = hero.getBoundingClientRect();
    const cx = rect.left + rect.width / 2;
    const cy = rect.top + Math.min(rect.height * 0.24, 190);
    targetX = Math.max(-1, Math.min(1, (e.clientX - cx) / (rect.width * 0.36)));
    targetY = Math.max(-1, Math.min(1, (e.clientY - cy) / 230));
    schedule();
  };

  const onPointerLeave = () => {
    targetX = 0;
    targetY = 0;
    schedule();
  };

  hero.addEventListener('pointermove', onPointerMove, { passive: true });
  hero.addEventListener('pointerleave', onPointerLeave, { passive: true });

  return () => {
    hero.removeEventListener('pointermove', onPointerMove);
    hero.removeEventListener('pointerleave', onPointerLeave);
    if (rafId) window.cancelAnimationFrame(rafId);
  };
}

/** The embedded AAC track follows the video clock through stalls, seeks and loops. */
function initSoundtrack(): CleanupFn {
  const video = document.querySelector<HTMLVideoElement>('[data-hero-video]');
  const button = document.querySelector<HTMLButtonElement>('[data-soundtrack]');
  if (!video || !button) return () => {};

  const syncButton = () => button.setAttribute('aria-pressed', String(!video.muted));
  const toggle = () => {
    video.muted = !video.muted;
    syncButton();
  };
  const show = () => {
    button.hidden = false;
    syncButton();
  };
  const hide = () => {
    button.hidden = true;
    video.muted = true;
    syncButton();
  };

  button.addEventListener('click', toggle);
  video.addEventListener('playing', show);
  video.addEventListener('volumechange', syncButton);
  video.addEventListener('pause', hide);
  video.addEventListener('emptied', hide);
  return () => {
    hide();
    button.removeEventListener('click', toggle);
    video.removeEventListener('playing', show);
    video.removeEventListener('volumechange', syncButton);
    video.removeEventListener('pause', hide);
    video.removeEventListener('emptied', hide);
  };
}

type Connection = EventTarget & { saveData?: boolean; effectiveType?: string };

/** Gate the Hero by scroll progress and both videos by visibility and preferences. */
export function initShowcaseVideos(): CleanupFn {
  const videos = Array.from(document.querySelectorAll<HTMLVideoElement>('video[data-video-src]'));
  if (!videos.length || !('IntersectionObserver' in window)) return () => {};

  const motion = window.matchMedia(REDUCED_MOTION_MQ);
  const connection = (navigator as Navigator & { connection?: Connection }).connection;
  const visible = new Set<HTMLVideoElement>();
  const disposeSoundtrack = initSoundtrack();
  const hero = document.querySelector<HTMLVideoElement>('[data-hero-video]');
  let unfolded = false;
  const revealFilm = () => hero?.setAttribute('data-playing', '');
  hero?.addEventListener('playing', revealFilm);
  const manual = new Set<HTMLVideoElement>();
  const blocked = new Set<HTMLVideoElement>();
  const controls = videos.map(video => {
    const button = video.parentElement!.querySelector<HTMLButtonElement>('.showcase-play')!;
    const play = () => {
      manual.add(video);
      blocked.delete(video);
      update();
    };
    button.addEventListener('click', play);
    return { video, button, play };
  });

  const showPoster = (video: HTMLVideoElement) => {
    video.removeAttribute('data-playing');
    if (!video.hasAttribute('src')) return;
    video.pause();
    video.removeAttribute('src');
    video.load();
  };

  const update = () => {
    // A browser's estimated 3G speed can fluctuate even on a local connection.
    const saveData = connection?.saveData || ['slow-2g', '2g'].includes(connection?.effectiveType ?? '');
    for (const { video, button } of controls) {
      const inView = !document.hidden && visible.has(video);
      if (!inView) manual.delete(video);
      const needsClick = blocked.has(video) || ((motion.matches || saveData) && !manual.has(video));
      button.hidden = !needsClick;
      if (needsClick || (video === hero && !unfolded && !manual.has(video))) {
        showPoster(video);
      } else if (!inView) {
        video.pause();
      } else if (video.paused) {
        video.muted = true;
        if (!video.hasAttribute('src')) video.src = video.dataset.videoSrc!;
        video.play().catch((error: DOMException) => {
          // Scrolling away while play() is pending aborts it. Keep the buffered frame.
          if (error.name === 'AbortError' || !video.isConnected) return;
          blocked.add(video);
          button.hidden = false;
          showPoster(video);
        });
      }
    }
  };

  const disposeStage = initHeroStageUnfold(open => {
    unfolded = open;
    if (!open && hero) manual.delete(hero);
    update();
  });

  const observer = new IntersectionObserver((entries) => {
    for (const entry of entries) {
      const video = entry.target as HTMLVideoElement;
      if (entry.isIntersecting && entry.intersectionRatio > 0) visible.add(video);
      else visible.delete(video);
    }
    update();
  }, { threshold: [0, 0.01] });

  videos.forEach(video => observer.observe(video));
  document.addEventListener('visibilitychange', update);
  const onPreferenceChange = () => {
    manual.clear();
    update();
  };
  motion.addEventListener('change', onPreferenceChange);
  connection?.addEventListener('change', update);
  return () => {
    observer.disconnect();
    document.removeEventListener('visibilitychange', update);
    controls.forEach(({ button, play }) => button.removeEventListener('click', play));
    motion.removeEventListener('change', onPreferenceChange);
    connection?.removeEventListener('change', update);
    disposeStage();
    hero?.removeEventListener('playing', revealFilm);
    disposeSoundtrack();
    videos.forEach(showPoster);
  };
}

/** Share one scroll timeline between the transform and the playback gate. */
function initHeroStageUnfold(onChange: (open: boolean) => void): CleanupFn {
  const stage = document.querySelector<HTMLElement>('[data-hero-stage]');
  if (!stage) return () => {};

  const intro = document.querySelector<HTMLElement>('.hero-top');
  const actions = intro?.querySelector<HTMLElement>('.hero-actions');
  const header = document.querySelector<HTMLElement>('.site-header');
  const glow = stage.parentElement?.querySelector<HTMLElement>('[data-unfold-glow]');
  const motion = window.matchMedia(REDUCED_MOTION_MQ);
  let frame = 0;
  let open = false;

  const update = () => {
    frame = 0;
    // Fade the CTA row as a unit before it reaches the fixed navigation.
    if (intro && actions && header) {
      // The intro itself stays in flow while its children animate into place.
      const gap = intro.getBoundingClientRect().bottom - actions.offsetHeight - header.offsetHeight;
      const opacity = Math.max(0, Math.min(1, gap / 50));
      intro.style.setProperty('--intro-opacity', opacity.toFixed(3));
      actions.style.pointerEvents = opacity === 0 ? 'none' : '';
    }
    const distance = Math.min(400, Math.max(200, window.innerHeight * 0.42));
    const progress = Math.max(0, Math.min(1, window.scrollY / distance));
    const fold = motion.matches ? 0 : (1 - progress) ** 3;
    stage.style.setProperty('--hero-fold', fold.toFixed(4));
    if (glow) glow.style.opacity = (0.96 - 0.64 * fold).toFixed(3);

    // Start near the end of the ease-out. Only rewind near the top so small
    // scroll reversals never interrupt the film or reset its soundtrack.
    const next = open ? progress > 0.06 : progress >= 0.6;
    if (open !== next) {
      open = next;
      onChange(open);
    }
  };

  const onScroll = () => {
    if (!frame) frame = window.requestAnimationFrame(update);
  };

  update();
  motion.addEventListener('change', onScroll);
  window.addEventListener('scroll', onScroll, { passive: true });
  window.addEventListener('resize', onScroll, { passive: true });

  return () => {
    if (frame) window.cancelAnimationFrame(frame);
    motion.removeEventListener('change', onScroll);
    window.removeEventListener('scroll', onScroll);
    window.removeEventListener('resize', onScroll);
  };
}

/**
 * Full-page Spatial Ambient Atmosphere Engine:
 * Tracks which cinematic scene owns the viewport focal band and updates
 * the fixed GPU-composited ambient light canvas (`data-ambient-scene`):
 *   - hero:    restrained cold silver zenith
 *   - library: subtle deep-ocean cinema blue dark halo
 *   - hdr:     sinks completely to #000000 Pure Black Cinema
 *   - mvc3d:   deep-sea ice-blue luminous rim
 *   - wings:   soft warm-silver neutral ambient light
 *   - calm:    quiet obsidian charcoal for specs & download
 */
export function initSpatialAmbientEngine(): CleanupFn {
  const ambientRoot = document.querySelector<HTMLElement>('[data-ambient-canvas]');
  const scenes = Array.from(document.querySelectorAll<HTMLElement>('[data-scene]'));
  if (!ambientRoot || !scenes.length) return () => {};

  const setScene = (sceneName: string) => {
    if (ambientRoot.dataset.ambientScene !== sceneName) {
      ambientRoot.dataset.ambientScene = sceneName;
      document.documentElement.dataset.ambientScene = sceneName;
    }
  };

  if (prefersReducedMotion()) {
    setScene('hero');
    return () => {};
  }

  let ticking = false;

  const evaluateScene = () => {
    ticking = false;
    const vh = window.innerHeight || 900;
    const focalY = vh * 0.46;

    let chosen = scenes[0]?.dataset.scene ?? 'hero';
    let bestDist = Number.POSITIVE_INFINITY;

    for (const section of scenes) {
      const rect = section.getBoundingClientRect();
      // If the focal line is strictly inside this section, it owns the ambient atmosphere
      if (rect.top <= focalY && rect.bottom >= focalY) {
        chosen = section.dataset.scene ?? chosen;
        bestDist = 0;
        break;
      }
      const center = rect.top + rect.height * 0.5;
      const dist = Math.abs(center - focalY);
      if (dist < bestDist) {
        bestDist = dist;
        chosen = section.dataset.scene ?? chosen;
      }
    }

    setScene(chosen);
  };

  const onScroll = () => {
    if (!ticking) {
      ticking = true;
      window.requestAnimationFrame(evaluateScene);
    }
  };

  evaluateScene();
  window.addEventListener('scroll', onScroll, { passive: true });
  window.addEventListener('resize', onScroll, { passive: true });

  return () => {
    window.removeEventListener('scroll', onScroll);
    window.removeEventListener('resize', onScroll);
  };
}

/**
 * Subtle pointer-driven stereoscopic 3D tilt + reactive deep-ocean backlight
 * on the 3D Blu-ray cinema frame.
 */
export function initMvc3dTilt(): CleanupFn {
  if (prefersReducedMotion()) return () => {};
  if (!window.matchMedia('(hover: hover) and (pointer: fine)').matches) return () => {};

  const card = document.querySelector<HTMLElement>('[data-mvc-tilt]');
  if (!card) return () => {};

  const aura = card.parentElement?.querySelector<HTMLElement>('[data-mvc-aura]') ?? null;

  let tx = 0;
  let ty = 0;
  let cx = 0;
  let cy = 0;
  let rafId = 0;
  let running = false;

  const tick = () => {
    cx += (tx - cx) * 0.085;
    cy += (ty - cy) * 0.085;
    card.style.transform = `perspective(1180px) rotateX(${(-cy * 5.8).toFixed(2)}deg) rotateY(${(cx * 6.8).toFixed(2)}deg)`;
    if (aura) {
      aura.style.transform = `translate3d(${(cx * 18).toFixed(1)}px, ${(cy * 14).toFixed(1)}px, 0)`;
    }
    if (Math.abs(tx - cx) > 0.002 || Math.abs(ty - cy) > 0.002) {
      rafId = window.requestAnimationFrame(tick);
    } else {
      running = false;
    }
  };

  const kick = () => {
    if (!running) {
      running = true;
      rafId = window.requestAnimationFrame(tick);
    }
  };

  const onMove = (e: PointerEvent) => {
    const rect = card.getBoundingClientRect();
    tx = ((e.clientX - rect.left) / rect.width - 0.5) * 2;
    ty = ((e.clientY - rect.top) / rect.height - 0.5) * 2;
    kick();
  };

  const onLeave = () => {
    tx = 0;
    ty = 0;
    kick();
  };

  card.addEventListener('pointermove', onMove, { passive: true });
  card.addEventListener('pointerleave', onLeave, { passive: true });

  return () => {
    card.removeEventListener('pointermove', onMove);
    card.removeEventListener('pointerleave', onLeave);
    if (rafId) window.cancelAnimationFrame(rafId);
  };
}

export function initScrollReveals(): CleanupFn {
  const nodes = Array.from(document.querySelectorAll<HTMLElement>('[data-reveal]'));
  if (!nodes.length) return () => {};

  if (prefersReducedMotion() || typeof IntersectionObserver === 'undefined') {
    nodes.forEach((n) => n.classList.add('is-visible'));
    return () => {};
  }

  const observer = new IntersectionObserver(
    (entries) => {
      entries.forEach((entry) => {
        if (entry.isIntersecting) {
          entry.target.classList.add('is-visible');
          observer.unobserve(entry.target);
        }
      });
    },
    { threshold: 0.08, rootMargin: '0px 0px -4% 0px' },
  );

  nodes.forEach((el) => observer.observe(el));
  return () => observer.disconnect();
}

export function initGlassGazeHighlights(): CleanupFn {
  if (!window.matchMedia('(hover: hover) and (pointer: fine)').matches) return () => {};
  const cards = Array.from(document.querySelectorAll<HTMLElement>('.glass-gaze'));
  const cleanups: CleanupFn[] = [];

  for (const card of cards) {
    const onMove = (e: PointerEvent) => {
      const rect = card.getBoundingClientRect();
      const x = ((e.clientX - rect.left) / rect.width) * 100;
      const y = ((e.clientY - rect.top) / rect.height) * 100;
      card.style.setProperty('--mx', `${x.toFixed(1)}%`);
      card.style.setProperty('--my', `${y.toFixed(1)}%`);
    };
    card.addEventListener('pointermove', onMove, { passive: true });
    cleanups.push(() => card.removeEventListener('pointermove', onMove));
  }

  return () => cleanups.forEach((fn) => fn());
}

export function initNavScrollSpy(): CleanupFn {
  const navLinks = Array.from(document.querySelectorAll<HTMLAnchorElement>('[data-nav-link]'));
  if (!navLinks.length) return () => {};

  const navIds = new Set(
    navLinks
      .map((a) => a.getAttribute('href')?.replace(/^#/, '') ?? '')
      .filter(Boolean),
  );

  // Track all anchored main sections (including #specs between #wings and #download)
  const sections = Array.from(document.querySelectorAll<HTMLElement>('main section[id]')).filter(
    (el) => el.id !== 'top',
  );

  if (!sections.length) return () => {};

  let currentId = '';
  let initialized = false;
  let hashSyncLockUntil = 0;
  let hashDebounceTimer = 0;

  const syncUrlHash = (id: string) => {
    try {
      const targetHash = id ? `#${id}` : '';
      if (window.location.hash === targetHash) return;
      const nextUrl = `${window.location.pathname}${window.location.search}${targetHash}`;
      window.history.replaceState(null, '', nextUrl);
    } catch {
      // Ignore restricted history environments (e.g. sandboxed iframes / file://)
    }
  };

  const setActive = (id: string, allowHashSync: boolean) => {
    const changed = currentId !== id;
    currentId = id;

    if (changed || !initialized) {
      const activeNavId = navIds.has(id) ? id : '';
      navLinks.forEach((link) => {
        const isMatch = activeNavId !== '' && link.getAttribute('href') === `#${activeNavId}`;
        link.classList.toggle('is-active', isMatch);
        if (isMatch) link.setAttribute('aria-current', 'true');
        else link.removeAttribute('aria-current');
      });
    }

    if (allowHashSync && Date.now() >= hashSyncLockUntil) {
      if (hashDebounceTimer) window.clearTimeout(hashDebounceTimer);
      hashDebounceTimer = window.setTimeout(() => {
        syncUrlHash(currentId);
      }, 90);
    }
  };

  let ticking = false;

  const evaluate = (allowHashSync: boolean) => {
    ticking = false;
    const vh = window.innerHeight || 900;
    const focalY = vh * 0.42;

    // If scrolled all the way to the bottom, ensure the final section (#download) activates
    const docHeight = document.documentElement.scrollHeight;
    if (window.scrollY > 80 && window.scrollY + vh >= docHeight - 24) {
      const last = sections[sections.length - 1];
      if (last) {
        setActive(last.id, allowHashSync);
        initialized = true;
        return;
      }
    }

    const firstRect = sections[0]?.getBoundingClientRect();
    if (firstRect && firstRect.top > focalY) {
      setActive('', allowHashSync);
      initialized = true;
      return;
    }

    let matched = '';
    for (const section of sections) {
      const rect = section.getBoundingClientRect();
      if (rect.top <= focalY) {
        matched = section.id;
      }
    }
    setActive(matched, allowHashSync);
    initialized = true;
  };

  const onScroll = () => {
    if (!ticking) {
      ticking = true;
      window.requestAnimationFrame(() => evaluate(true));
    }
  };

  const onAnchorClick = (e: Event) => {
    const anchor = (e.target as Element | null)?.closest<HTMLAnchorElement>('a[href^="#"]');
    if (!anchor) return;
    const targetId = anchor.getAttribute('href')?.replace(/^#/, '') ?? '';
    // Pause scroll-driven hash updates briefly while smooth scrolling to clicked target
    hashSyncLockUntil = Date.now() + 700;
    if (hashDebounceTimer) window.clearTimeout(hashDebounceTimer);
    if (targetId === 'top') {
      syncUrlHash('');
      setActive('', false);
    } else if (targetId) {
      syncUrlHash(targetId);
      setActive(targetId, false);
    }
  };

  const onHashChange = () => {
    const id = window.location.hash.replace(/^#/, '');
    if (id === 'top') {
      syncUrlHash('');
      setActive('', false);
    } else {
      setActive(id, false);
    }
  };

  evaluate(false);
  window.addEventListener('scroll', onScroll, { passive: true });
  window.addEventListener('resize', onScroll, { passive: true });
  window.addEventListener('hashchange', onHashChange);
  document.addEventListener('click', onAnchorClick, true);

  return () => {
    if (hashDebounceTimer) window.clearTimeout(hashDebounceTimer);
    window.removeEventListener('scroll', onScroll);
    window.removeEventListener('resize', onScroll);
    window.removeEventListener('hashchange', onHashChange);
    document.removeEventListener('click', onAnchorClick, true);
  };
}

export async function copyToClipboard(text: string): Promise<boolean> {
  try {
    if (navigator.clipboard && window.isSecureContext) {
      await navigator.clipboard.writeText(text);
      return true;
    }
  } catch {
    // Fallback below
  }
  try {
    const area = document.createElement('textarea');
    area.value = text;
    area.style.position = 'fixed';
    area.style.opacity = '0';
    area.style.pointerEvents = 'none';
    document.body.appendChild(area);
    area.focus();
    area.select();
    const ok = document.execCommand('copy');
    document.body.removeChild(area);
    return ok;
  } catch {
    return false;
  }
}
