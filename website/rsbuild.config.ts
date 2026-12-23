import { defineConfig } from '@rsbuild/core';

export default defineConfig({
  source: {
    entry: {
      index: './src/main.ts',
    },
  },
  html: {
    template: './index.html',
  },
  output: {
    distPath: {
      root: 'dist',
    },
    // Relative assetPrefix ensures dist/ deploys cleanly on root domains,
    // Cloudflare Pages, Vercel, and GitHub Pages subpaths without rebuilding.
    assetPrefix: './',
    sourceMap: {
      js: false,
      css: false,
    },
  },
  server: {
    publicDir: {
      name: 'public',
      copyOnBuild: true,
    },
  },
});
