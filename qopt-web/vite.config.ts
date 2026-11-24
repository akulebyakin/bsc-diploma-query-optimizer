/// <reference types="vitest/config" />
import { fileURLToPath, URL } from 'node:url';
import react from '@vitejs/plugin-react';
import { visualizer } from 'rollup-plugin-visualizer';
import { defineConfig, type PluginOption } from 'vite';

// `npm run analyze` passes --analyze after "--"; the treemap goes to dist/bundle-report.html.
const analyze = process.argv.includes('--analyze');

export default defineConfig(({ mode }) => ({
  // The static demo (GitHub Pages) lives under /<repository>/; VITE_BASE overrides it, "/" everywhere else.
  base: mode === 'demo' ? (process.env.VITE_BASE ?? '/') : '/',
  plugins: [
    react(),
    analyze &&
      (visualizer({
        filename: 'dist/bundle-report.html',
        gzipSize: true,
        template: 'treemap',
      }) as PluginOption),
  ],
  resolve: { alias: { '@': fileURLToPath(new URL('./src', import.meta.url)) } },
  css: { modules: { localsConvention: 'camelCaseOnly' } },
  build: {
    target: 'es2022',
    // No public source maps: the repository is private and the demo build is published (Cloudflare Pages).
    sourcemap: mode === 'demo' ? false : 'hidden',
    rollupOptions: {
      output: {
        // Long-lived vendor chunks: React and the router change rarely, so browsers keep them cached.
        manualChunks: {
          react: ['react', 'react-dom', 'react-router'],
          query: ['@tanstack/react-query', 'zustand'],
          forms: ['react-hook-form', 'zod', '@hookform/resolvers'],
        },
      },
    },
  },
  server: { port: 5173, strictPort: true },
  test: {
    globals: true,
    environment: 'jsdom',
    setupFiles: ['./src/test/setup.ts'],
    // Node 22+ has its own experimental localStorage that hides the one of jsdom; turn it off in the workers.
    poolOptions: { forks: { execArgv: ['--no-experimental-webstorage'] } },
    include: ['src/**/*.test.{ts,tsx}'],
    css: { modules: { classNameStrategy: 'non-scoped' } },
    coverage: {
      reporter: ['text', 'html'],
      include: ['src/**/*.{ts,tsx}'],
      exclude: ['src/**/*.gen.ts', 'src/mocks/**'],
    },
  },
}));
