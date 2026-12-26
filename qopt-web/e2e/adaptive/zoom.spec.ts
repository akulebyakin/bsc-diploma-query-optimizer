import { expect, test } from '@playwright/test';
import { SignInPage } from '../pages';
import { deviceOf, layoutProblems } from './checks';
import { screens } from './screens';

/*
 * Browser zoom of a 1280 x 800 window (WCAG 1.4.4 and 1.4.10). Zoom makes CSS pixels larger: at 200 % the page
 * has 640 x 400 CSS px at a pixel ratio of 2, at 400 % 320 x 200 CSS px at 4. Playwright cannot press Ctrl and +,
 * so the test opens the page with exactly that viewport and pixel ratio, which is what the page sees when zoomed.
 */
const zooms = [
  { zoom: 200, viewport: { width: 640, height: 400 }, deviceScaleFactor: 2 },
  { zoom: 400, viewport: { width: 320, height: 200 }, deviceScaleFactor: 4 },
];

for (const z of zooms) {
  test.describe(`${z.zoom} % zoom`, () => {
    test.use({
      viewport: z.viewport,
      deviceScaleFactor: z.deviceScaleFactor,
      isMobile: false,
      hasTouch: false,
    });

    for (const screen of screens.filter((s) => !s.open)) {
      test(`${screen.name}: no content or function is lost`, async ({ page }, info) => {
        test.skip(deviceOf(info).variant !== 'desktop', 'zoom is a desktop browser feature');
        await SignInPage.as(page, screen.account, screen.path);
        await expect(page.getByRole('heading', { name: screen.ready }).first()).toBeVisible();
        // Nothing scrolls sideways, overlaps or is cut off (code blocks and data tables scroll in their own box).
        expect(await layoutProblems(page, { touch: false })).toEqual([]);
        // Every section of the main navigation is still reachable.
        const sections = page.getByRole('navigation', { name: 'Sections' });
        for (const name of ['Problems', 'Suggestions', 'Verifications', 'Versions', 'Project settings']) {
          const link = sections.getByRole('link', { name });
          await link.scrollIntoViewIfNeeded();
          await expect(link).toBeVisible();
        }
        // The main action of the page can be reached and is not covered by a bar.
        const action = page.locator(
          'main [data-action] button, main a[data-action], main button[data-action]',
        );
        if ((await action.count()) > 0) {
          const first = action.first();
          // scrollIntoViewIfNeeded() leaves a button that lies behind the bottom bar where it is
          await first.evaluate((el) => el.scrollIntoView({ block: 'center' }));
          const box = (await first.boundingBox())!;
          const hit = await page.evaluate(
            ({ x, y }) => document.elementFromPoint(x, y)?.closest('button, a')?.textContent ?? '',
            { x: box.x + box.width / 2, y: box.y + box.height / 2 },
          );
          expect(hit).toBe(await first.textContent());
        }
      });
    }
  });
}
