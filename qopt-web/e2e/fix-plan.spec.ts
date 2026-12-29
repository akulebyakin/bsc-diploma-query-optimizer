import AxeBuilder from '@axe-core/playwright';
import { expect, test } from '@playwright/test';
import { ProblemDetails, SignInPage } from './pages';

/** From a problem to changed code that works (SCR-19, ADR 0091, ADR 0107), on the mock API. */
for (const scheme of ['light', 'dark'] as const) {
  test(`takes a fix through the plan (${scheme})`, async ({ page }) => {
    await page.emulateMedia({ colorScheme: scheme, reducedMotion: 'reduce' });
    const shell = await SignInPage.as(page, 'techLead', '/projects/1/problems/101');
    const details = ProblemDetails.pane(page, 'Same query repeated: visits');
    await details.addToPlan.click();
    await details.openFixPlan.click();

    const code = page.getByRole('region', { name: 'Change the code' });
    await code.getByText('Show the prompt').click();
    await expect(code.getByLabel('Prompt for the AI agent')).toContainText('Load visits in batches');
    const noViolations = async () => {
      const axe = await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag22aa']).analyze();
      expect(
        axe.violations.map((v) => `${v.id}: ${v.nodes.map((n) => n.target.join(' ')).join(', ')}`),
      ).toEqual([]);
    };
    await noViolations();

    // A press too early is asked about first and can be taken back.
    const running = page.getByRole('dialog', { name: 'Is the new code running with this fix?' });
    await code.getByRole('button', { name: 'Check live' }).click();
    await running.getByRole('button', { name: 'Yes, check live' }).click();
    const live = page.getByRole('region', { name: 'Check live' });
    await noViolations();
    await live.getByRole('button', { name: 'Not in the code yet' }).click();
    await code.getByRole('button', { name: 'Check live' }).click();
    await running.getByRole('button', { name: 'Yes, check live' }).click();

    await expect(page.getByText('A fix works live. It moved to Fixed.')).toBeVisible({ timeout: 20_000 });
    await page.getByRole('navigation', { name: 'Sections' }).getByRole('link', { name: 'Fixed' }).click();
    await expect(shell.title('Fixed')).toBeVisible();
    await expect(page.getByRole('table', { name: 'Fixed problems, newest first' })).toContainText(
      'Same query repeated: visits',
    );
    await noViolations();
  });
}
