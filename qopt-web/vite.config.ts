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
      provider: 'v8',
      reporter: ['text', 'text-summary', 'html', 'json-summary', 'lcov'],
      include: ['src/**/*.{ts,tsx}'],
      exclude: [
        // Generated from docs/api/openapi.yaml (npm run api:types); checked by api:check, not written by hand.
        'src/**/*.gen.ts',
        // Type declarations only: nothing to execute.
        'src/**/*.d.ts',
        // Test infrastructure: the mock API (checked against the contract by its own test) and test helpers.
        'src/mocks/**',
        'src/test/**',
        // Entry point: starts the Mock Service Worker and mounts the root. It cannot run in jsdom (no service
        // worker) and runs in every end-to-end test against the demo build.
        'src/main.tsx',
      ],
      // npm run test:coverage fails below this line coverage (issue #123).
      thresholds: { lines: 70 },
    },
  },
}));
