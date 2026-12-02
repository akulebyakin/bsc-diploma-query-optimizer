import { expect, test } from '@playwright/test';
import { SignInPage } from './pages';

/**
 * An expanded execution plan with long lines scrolls inside its own block; the page itself never becomes wider than
 * the window (frontend review, recommendation 1).
 */
for (const width of [1440, 1024, 390]) {
  test(`expanded plans with long lines do not widen the page at ${width} px`, async ({ page }) => {
    await page.setViewportSize({ width, height: 900 });
    await SignInPage.as(page, 'techLead', '/projects/1/verifications/301');
    await expect(page.getByRole('heading', { level: 1, name: 'Verification result' })).toBeVisible();
    await page.locator('summary', { hasText: 'Execution plans before and after' }).click();
    const after = page.getByRole('region', { name: 'Plan after' });
    await expect(after).toBeVisible();

    const page_ = await page.evaluate(() => ({
      scroll: document.documentElement.scrollWidth,
      client: document.documentElement.clientWidth,
    }));
    expect(page_.scroll).toBeLessThanOrEqual(page_.client);
    // The long line is still there: the plan block scrolls on its own.
    const block = after.locator('pre');
    const scroll = await block.evaluate((el) => ({ scroll: el.scrollWidth, client: el.clientWidth }));
    expect(scroll.scroll).toBeGreaterThan(scroll.client);
    const box = await block.boundingBox();
    expect(box!.x + box!.width).toBeLessThanOrEqual(width);
  });
}
