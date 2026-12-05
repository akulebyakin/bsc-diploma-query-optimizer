/// <reference types="vitest/config" />
import { rmSync } from 'node:fs';
import { join } from 'node:path';
import { fileURLToPath, URL } from 'node:url';
import react from '@vitejs/plugin-react';
import { visualizer } from 'rollup-plugin-visualizer';
import { defineConfig, loadEnv, type Plugin, type PluginOption, type ProxyOptions } from 'vite';

// `npm run analyze` passes --analyze after "--"; the treemap goes to dist/bundle-report.html.
const analyze = process.argv.includes('--analyze');

/**
 * Builds on the real API (production, `stack`) do not ship the Mock Service Worker script that public/ holds for
 * the mock builds; the application code of the mock is already left out because VITE_API_MOCK is a build constant.
 * scripts/check-production-build.mjs checks the result.
 */
function withoutMockWorker(useMockApi: boolean): Plugin {
  let outDir = 'dist';
  return {
    name: 'qopt-without-mock-worker',
    apply: 'build',
    configResolved(config) {
      outDir = config.build.outDir;
    },
    closeBundle() {
      if (!useMockApi) rmSync(join(outDir, 'mockServiceWorker.js'), { force: true });
    },
  };
}

/**
 * `npm run dev:stack`: the development server on the real API of the local Docker Compose stack (reverse proxy on
 * QOPT_STACK_URL, default http://localhost:8088). The JSON API, the sign-in start and callback, and the sign-out go to
 * the stack; the Host header is kept, so qopt-api builds its redirect addresses for this server
 * (docs/frontend/README.md, "Development against the local stack"). The live telemetry stream
 * (/api/v1/projects/{id}/live/stream, Server-Sent Events) goes through the same route: the proxy pipes the response
 * without buffering or compression, so events arrive as the server writes them.
 */
function stackProxy(target: string): Record<string, ProxyOptions> {
  const route: ProxyOptions = { target, changeOrigin: false, xfwd: true };
  return {
    '/api': route,
    '/oauth2': route,
    '/login/oauth2': route,
    '^/logout$': route,
  };
}

export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), ['VITE_', 'QOPT_']);
  const useMockApi = env.VITE_API_MOCK === 'true';
  return {
    // The static demo (GitHub Pages) lives under /<repository>/; VITE_BASE overrides it, "/" everywhere else.
    base: mode === 'demo' ? (process.env.VITE_BASE ?? '/') : '/',
    plugins: [
      react(),
      withoutMockWorker(useMockApi),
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
    server: {
      port: 5173,
      strictPort: true,
      proxy: mode === 'stack' ? stackProxy(env.QOPT_STACK_URL || 'http://localhost:8088') : undefined,
    },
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
  };
});
