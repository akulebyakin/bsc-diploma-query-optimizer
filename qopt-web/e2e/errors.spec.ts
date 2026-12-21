import { expect, test } from '@playwright/test';
import { accounts, AppShell, ProblemsPage, SignInPage, SystemPage } from './pages';

test('SC1-E1: a wrong password shows ERR-01 on the demo sign-in page and keeps the e-mail', async ({
  page,
}) => {
  const signIn = new SignInPage(page);
  await signIn.goto();
  await signIn.signIn(accounts.techLead, 'not-the-password');
  await expect(signIn.alert).toHaveText(
    'The e-mail address or password is incorrect. Check them and try again.',
  );
  await expect(signIn.demoHeading).toBeVisible();
  await expect(signIn.email).toHaveValue(accounts.techLead);
});

test('ERR-02: a deactivated account is sent back to the sign-in page with the refusal', async ({ page }) => {
  const signIn = new SignInPage(page);
  await signIn.goto('/projects/1/problems');
  await signIn.signIn(accounts.deactivated);
  await expect(signIn.heading).toBeVisible();
  await expect(signIn.alert).toHaveText('Your account is deactivated. Ask an administrator to activate it.');
  await expect(page).toHaveURL(/\/sign-in\?error=ACCOUNT_DEACTIVATED/);
});

test('ERR-11: a server error on the problem list is shown in place with "Try again"', async ({ page }) => {
  await SignInPage.as(page, 'developer', '/projects/1/problems');
  const problems = new ProblemsPage(page);
  // The mock answers the problem list with 500 while this flag is set (src/mocks/handlers.ts).
  await page.evaluate(() => sessionStorage.setItem('qopt.mock.fail', 'problems'));
  await page.reload();
  await expect(problems.loadError).toBeVisible();
  await expect(page.getByRole('group', { name: 'Filters' })).toBeVisible();
  await page.evaluate(() => sessionStorage.removeItem('qopt.mock.fail'));
  await problems.tryAgain.click();
  await expect(problems.problemLink('Visits loaded one pet at a time')).toBeVisible();
  await expect(problems.loadError).toBeHidden();
});

test('403: a developer who opens Administration sees "Access denied"', async ({ page }) => {
  const shell = await SignInPage.as(page, 'developer', '/admin/users');
  const system = new SystemPage(page);
  await expect(system.accessDenied).toBeVisible();
  await expect(shell.section('Administration')).toHaveCount(0);
  await system.backToProblems.click();
  await expect(new ProblemsPage(page).heading).toBeVisible();
});

test('404: an unknown problem and an unknown address show "Page not found"', async ({ page }) => {
  await SignInPage.as(page, 'developer', '/projects/1/problems/999?view=full');
  const system = new SystemPage(page);
  await expect(system.notFoundText).toBeVisible();
  await page.goto('/no-such-page');
  await expect(system.notFound).toBeVisible();
});

test('401: a guest is sent to sign in and returns to the page asked for', async ({ page }) => {
  await page.goto('/projects/1/verifications');
  await expect(page).toHaveURL(/\/sign-in\?next=/);
  await new SignInPage(page).signIn(accounts.developer);
  await expect(new AppShell(page).title('Verifications')).toBeVisible();
});

test('I-01: signing out returns to the sign-in page with a notice', async ({ page }) => {
  const shell = await SignInPage.as(page, 'developer');
  await shell.signOut();
  const signIn = new SignInPage(page);
  await expect(signIn.heading).toBeVisible();
  await expect(page.getByRole('status').filter({ hasText: 'Signed out' })).toBeVisible();
  // The session is gone on the (mock) server too: a reload stays on the sign-in page.
  await page.goto('/projects/1/problems');
  await expect(page).toHaveURL(/\/sign-in\?next=/);
});

test('C-03: the author cancels a queued verification (PATCH status CANCELLED)', async ({ page }) => {
  const shell = await SignInPage.as(page, 'developer', '/projects/1/suggestions/206/verify');
  await page.getByRole('button', { name: 'Start verification' }).click();
  await page.getByRole('button', { name: 'Cancel verification' }).click();
  const dialog = page.getByRole('dialog', { name: 'Cancel this verification?' });
  await dialog.getByRole('button', { name: 'Cancel verification' }).click();
  await expect(
    shell.message('Verification cancelled. Nothing was changed. You can start it again.'),
  ).toBeVisible();
});

test('C-05: the administrator deactivates a user (PATCH active false)', async ({ page }) => {
  const shell = await SignInPage.as(page, 'admin', '/admin/users');
  const row = page.getByRole('row').filter({ hasText: 'dba@example.org' });
  await row.getByRole('button', { name: 'Deactivate' }).click();
  await page
    .getByRole('dialog', { name: 'Deactivate this user?' })
    .getByRole('button', { name: 'Deactivate' })
    .click();
  await expect(shell.message('User deactivated.')).toBeVisible();
  await expect(row.getByText('Deactivated')).toBeVisible();
});
