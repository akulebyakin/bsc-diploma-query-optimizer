import { defineConfig, devices } from '@playwright/test';

/**
 * System test (step B12): the production build of the SPA on the real services of the Docker Compose stack, signed in
 * through Keycloak. Started by scripts/system/system-test.sh, which brings up the stack, prepares the database copy
 * and passes the addresses and the first administrator in the environment (see support/env.ts). No web server and no
 * mock: the tests fail if the stack is not running.
 */
export default defineConfig({
  testDir: '.',
  testMatch: '*.spec.ts',
  // one browser, one scenario: the steps build on each other (accounts, project, analysis, verification)
  workers: 1,
  fullyParallel: false,
  forbidOnly: Boolean(process.env.CI),
  retries: 0,
  timeout: 10 * 60_000,
  expect: { timeout: 15_000 },
  outputDir: '../../test-results/system',
  reporter: process.env.CI
    ? [['list'], ['html', { open: 'never', outputFolder: '../../playwright-report/system' }]]
    : [['list']],
  use: {
    ...devices['Desktop Chrome'],
    baseURL: process.env.QOPT_SYSTEM_URL ?? 'http://localhost:8088',
    viewport: { width: 1440, height: 900 },
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
    // QOPT_CHROMIUM_PATH: a Chromium already installed on the machine instead of Playwright's download
    launchOptions: process.env.QOPT_CHROMIUM_PATH ? { executablePath: process.env.QOPT_CHROMIUM_PATH } : {},
  },
});
