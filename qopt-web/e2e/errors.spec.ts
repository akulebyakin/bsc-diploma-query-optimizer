import { expect, test } from '@playwright/test';
import { accounts, AppShell, ProblemsPage, SignInPage, SystemPage } from './pages';

test('SC1-E1: a wrong password shows ERR-01 and keeps the e-mail', async ({ page }) => {
  const signIn = new SignInPage(page);
  await signIn.goto();
  await signIn.signIn(accounts.techLead, 'not-the-password');
  await expect(signIn.alert).toHaveText(
    'The e-mail address or password is incorrect. Check them and try again.',
  );
  await expect(signIn.email).toHaveValue(accounts.techLead);
});

test('ERR-02: a deactivated account cannot sign in', async ({ page }) => {
  const signIn = new SignInPage(page);
  await signIn.goto();
  await signIn.signIn(accounts.deactivated);
  await expect(signIn.alert).toHaveText('Your account is deactivated. Ask an administrator to activate it.');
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
  await expect(page.getByText('You have signed out.')).toBeVisible();
});
