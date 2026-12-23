/**
 * Hand-crafted minimalist monochrome SVG iconography matching PureVideo's
 * exact PICO OS 6 geometry (Icons.kt & CinemaBadges.kt).
 */

/** Official-proportion solid Dolby Double-D mark matching PureVideo Icons.kt */
export const SVG_DOLBY_DOUBLE_D = `<svg class="badge-dd" viewBox="0 0 22 14" width="16" height="10" aria-hidden="true" focusable="false">
  <path fill="currentColor" d="M1 1.2H4.2A5.8 5.8 0 0 1 4.2 12.8H1Z"/>
  <path fill="currentColor" d="M21 1.2H17.8A5.8 5.8 0 0 0 17.8 12.8H21Z"/>
</svg>`;

/** VisionOS / PICO OS 6 minimal Passthrough viewfinder (Icons.kt ScenePassthrough) */
export const SVG_SCENE_PASSTHROUGH = `<svg viewBox="0 0 24 24" width="16" height="16" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
  <path d="M4.2 8.6V6.4Q4.2 4.4 6.2 4.4H8.6M15.4 4.4H17.8Q19.8 4.4 19.8 6.4V8.6M19.8 15.4V17.6Q19.8 19.6 17.8 19.6H15.4M8.6 19.6H6.2Q4.2 19.6 4.2 17.6V15.4"/>
  <circle cx="12" cy="12" r="2.5" fill="currentColor" stroke="none"/>
</svg>`;

/** Minimal half-lit / half-dimmed circle (Icons.kt SceneDimmed) */
export const SVG_SCENE_DIMMED = `<svg viewBox="0 0 24 24" width="16" height="16" fill="none" stroke="currentColor" stroke-width="1.85" aria-hidden="true">
  <circle cx="12" cy="12" r="7.4"/>
  <path d="M12 4.6A7.4 7.4 0 0 1 12 19.4Z" fill="currentColor" stroke="none"/>
</svg>`;

/** Minimal crescent moon + crisp star for Pure Black Cinema (Icons.kt ScenePureBlack) */
export const SVG_SCENE_PURE_BLACK = `<svg viewBox="0 0 24 24" width="16" height="16" fill="currentColor" aria-hidden="true">
  <path d="M14.6 4.8a7.5 7.5 0 1 0 4.7 11.7 6 6 0 1 1-4.7-11.7Z"/>
  <path d="M18.2 5.8l.6 1.5 1.5.6-1.5.6-.6 1.5-.6-1.5-1.5-.6 1.5-.6.6-1.5Z"/>
</svg>`;

export const SVG_SPARK = `<svg viewBox="0 0 20 20" width="15" height="15" fill="currentColor" aria-hidden="true">
  <path d="M10 2.5 11.9 8.1 17.5 10l-5.6 1.9L10 17.5l-1.9-5.6L2.5 10l5.6-1.9L10 2.5Z"/>
</svg>`;

export const SVG_SPLIT = `<svg viewBox="0 0 20 20" width="15" height="15" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
  <path d="M10 3v14"/>
  <path d="M6.5 7 3.5 10l3 3"/>
  <path d="M13.5 7l3 3-3 3"/>
</svg>`;

export const SVG_DOWNLOAD = `<svg viewBox="0 0 20 20" width="16" height="16" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
  <path d="M10 3.25v9.25"/>
  <path d="M6.25 9.25 10 13l3.75-3.75"/>
  <path d="M3.75 15.75h12.5"/>
</svg>`;

export const SVG_ARROW_DOWN = `<svg viewBox="0 0 20 20" width="16" height="16" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
  <path d="M10 4v11.5"/>
  <path d="M5.75 11.25 10 15.5l4.25-4.25"/>
</svg>`;

export const SVG_EXTERNAL = `<svg viewBox="0 0 20 20" width="14" height="14" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
  <path d="M7.5 5.25h7.25v7.25"/>
  <path d="M14.75 5.25 5.75 14.25"/>
</svg>`;

export const SVG_COPY = `<svg viewBox="0 0 20 20" width="15" height="15" fill="none" stroke="currentColor" stroke-width="1.65" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
  <rect x="7.25" y="7.25" width="9.25" height="9.25" rx="2"/>
  <path d="M4.75 12.75H4a1.5 1.5 0 0 1-1.5-1.5V4A1.5 1.5 0 0 1 4 2.5h7.25a1.5 1.5 0 0 1 1.5 1.5v.75"/>
</svg>`;

export const SVG_CHECK = `<svg viewBox="0 0 20 20" width="15" height="15" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
  <path d="M4.5 10.5 8.25 14.25 15.75 6.25"/>
</svg>`;

export const SVG_GITHUB = `<svg viewBox="0 0 20 20" width="16" height="16" fill="currentColor" aria-hidden="true">
  <path fill-rule="evenodd" clip-rule="evenodd" d="M10 1.8a8.2 8.2 0 0 0-2.59 15.98c.41.08.56-.18.56-.39 0-.2-.01-.85-.01-1.55-2.08.38-2.62-.51-2.79-.98-.09-.24-.5-.98-.85-1.18-.29-.16-.7-.54-.01-.55.65-.01 1.11.6 1.27.85.74 1.25 1.93.9 2.4.68.07-.54.29-.9.52-1.11-1.84-.21-3.77-.92-3.77-4.09 0-.9.32-1.65.85-2.23-.08-.21-.37-1.06.08-2.2 0 0 .7-.22 2.28.85a7.7 7.7 0 0 1 4.16 0c1.58-1.08 2.28-.85 2.28-.85.45 1.14.16 1.99.08 2.2.53.58.85 1.32.85 2.23 0 3.18-1.94 3.88-3.78 4.09.3.26.56.76.56 1.54 0 1.11-.01 2.01-.01 2.28 0 .22.15.48.56.39A8.2 8.2 0 0 0 10 1.8Z"/>
</svg>`;
