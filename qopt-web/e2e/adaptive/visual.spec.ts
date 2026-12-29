import { expect, test } from '@playwright/test';
import { deviceOf, useScheme } from './checks';
import { openScreen, screens } from './screens';

/*
 * Visual snapshots of the key screens in Light and Dark on the Mobile, Tablet and Desktop variants (ADR 0014).
 * The reference images are made on Linux (CI and the Playwright container: npm run test:visual:update), because
 * fonts render differently on other systems; on macOS or Windows these tests are skipped unless VISUAL=1.
 */
const linux = process.platform === 'linux' || process.env.VISUAL === '1';

for (const scheme of ['light', 'dark'] as const) {
  for (const screen of screens) {
    test(`${screen.name} looks as approved in ${scheme}`, async ({ page }, info) => {
      const { variant } = deviceOf(info);
      test.skip(!variant, 'snapshots of the Mobile, Tablet and Desktop variants only');
      test.skip(!linux, 'reference images are made on Linux');
      await useScheme(page, scheme);
      await openScreen(page, screen);
      // Relative times ("2 minutes ago"), the running clock and the moving dots of Live change between runs.
      await expect(page).toHaveScreenshot(`${screen.id}-${scheme}.png`, {
        fullPage: !screen.open,
        mask: [
          page.locator('time'),
          page.locator('[data-elapsed]'),
          page.getByRole('img', { name: /of one minute/ }),
        ],
      });
    });
  }
}
