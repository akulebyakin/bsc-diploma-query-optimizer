import { defineConfig, devices, type Project } from '@playwright/test';

/** What a device project expects from the layout (ADR 0014); the adaptive tests read it from project metadata. */
export interface DeviceMetadata {
  navigation: 'icon-row' | 'tab-bar' | 'rail' | 'sidebar';
  panes: 1 | 2 | 3;
  touch: boolean;
  /** Visual snapshots and axe checks run on the three design variants only (Mobile, Tablet, Desktop). */
  variant?: 'mobile' | 'tablet' | 'desktop';
}

/**
 * Emulated devices for e2e/adaptive (ADR 0014). Every project runs in Chromium so that one browser is installed in
 * CI; the descriptors give the viewport, pixel ratio, touch and mobile user agent of the real device.
 */
const device = (
  name: string,
  use: Project['use'],
  metadata: DeviceMetadata,
): Project & { metadata: DeviceMetadata } => ({
  name,
  testMatch: 'adaptive/**/*.spec.ts',
  use: { ...use, browserName: 'chromium', defaultBrowserType: 'chromium' },
  metadata,
});
const desktop = (width: number, height: number) => ({
  ...devices['Desktop Chrome'],
  viewport: { width, height },
  deviceScaleFactor: 1,
});

const baseURL = process.env.QOPT_E2E_BASE_URL ?? 'http://localhost:4173';

/**
 * The first-visit tour (ADR 0057) would cover every page under test: the demo users (ids 1-5, src/mocks/data.ts)
 * start as having seen it. e2e/product-tour.spec.ts starts from an empty storage instead.
 */
const tourSeen = {
  cookies: [],
  origins: [
    {
      origin: new URL(baseURL).origin,
      localStorage: [{ name: 'qopt.tour.seen', value: JSON.stringify([1, 2, 3, 4, 5]) }],
    },
  ],
};

const deviceProjects = [
  device(
    'watch',
    { viewport: { width: 198, height: 242 }, deviceScaleFactor: 2, isMobile: true, hasTouch: true },
    {
      navigation: 'icon-row',
      panes: 1,
      touch: true,
    },
  ),
  device('iphone-se', devices['iPhone SE'], { navigation: 'tab-bar', panes: 1, touch: true }),
  device('iphone-15', devices['iPhone 15'], {
    navigation: 'tab-bar',
    panes: 1,
    touch: true,
    variant: 'mobile',
  }),
  device('pixel-7', devices['Pixel 7'], { navigation: 'tab-bar', panes: 1, touch: true }),
  device('pixel-7-landscape', devices['Pixel 7 landscape'], { navigation: 'rail', panes: 1, touch: true }),
  device('ipad', devices['iPad Pro 11'], { navigation: 'rail', panes: 1, touch: true, variant: 'tablet' }),
  device('ipad-landscape', devices['iPad Pro 11 landscape'], {
    navigation: 'sidebar',
    panes: 2,
    touch: true,
  }),
  device('galaxy-fold', devices['Galaxy Z Fold 6'], { navigation: 'rail', panes: 2, touch: true }),
  device('desktop-1440', desktop(1440, 900), {
    navigation: 'sidebar',
    panes: 2,
    touch: false,
    variant: 'desktop',
  }),
  device('4k', desktop(3840, 2160), { navigation: 'sidebar', panes: 2, touch: false }),
  device('ultrawide', desktop(3440, 1440), { navigation: 'sidebar', panes: 3, touch: false }),
];

/**
 * End-to-end tests run against the production build with the mock API (npm run build:demo), served by
 * `vite preview`. No backend and no database are needed.
 */
export default defineConfig({
  testDir: './e2e',
  timeout: 60_000,
  fullyParallel: true,
  forbidOnly: Boolean(process.env.CI),
  retries: process.env.CI ? 1 : 0,
  reporter: process.env.CI ? [['github'], ['html', { open: 'never' }]] : [['list']],
  use: {
    // QOPT_E2E_BASE_URL: tests in the Linux container reach the preview server of the host (test:visual:update).
    baseURL,
    storageState: tourSeen,
    trace: 'retain-on-failure',
    viewport: { width: 1440, height: 900 },
    permissions: ['clipboard-read', 'clipboard-write'],
  },
  // Visual snapshots (e2e/adaptive/visual.spec.ts) are compared without the platform in the name; they are made
  // and checked on Linux (CI, or `npm run test:visual:update` in the Playwright container), where fonts render
  // the same way.
  snapshotPathTemplate: '{testDir}/__screenshots__/{projectName}/{arg}{ext}',
  expect: { timeout: 10_000, toHaveScreenshot: { maxDiffPixelRatio: 0.01, animations: 'disabled' } },
  projects: [
    {
      name: 'chromium',
      // e2e/system runs against the Docker Compose stack with its own configuration (npm run test:system)
      testIgnore: ['adaptive/**', 'system/**'],
      use: { ...devices['Desktop Chrome'], viewport: { width: 1440, height: 900 } },
    },
    ...deviceProjects,
  ],
  webServer: process.env.QOPT_E2E_BASE_URL
    ? undefined
    : {
        command: 'npx vite preview --port 4173 --strictPort',
        url: 'http://localhost:4173',
        reuseExistingServer: !process.env.CI,
        timeout: 60_000,
      },
});
