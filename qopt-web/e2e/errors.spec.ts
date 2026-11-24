import { expect, test } from '@playwright/test';
import { signIn } from './helpers';

test('SC1-E1: a wrong password shows ERR-01 and keeps the e-mail', async ({ page }) => {
  await page.goto('/sign-in');
  await page.getByLabel('E-mail address').fill('tech.lead@example.org');
  await page.getByLabel('Password', { exact: true }).fill('not-the-password');
  await page.getByRole('button', { name: 'Sign in' }).click();
  await expect(page.getByRole('alert')).toHaveText(
    'The e-mail address or password is incorrect. Check them and try again.',
  );
  await expect(page.getByLabel('E-mail address')).toHaveValue('tech.lead@example.org');
});

test('ERR-11: a server error on the problem list is shown in place with "Try again"', async ({ page }) => {
  await signIn(page, 'developer@example.org', '/projects/1/problems');
  await page.evaluate(() => sessionStorage.setItem('qopt.mock.fail', 'problems'));
  await page.reload();
  await expect(
    page.getByText('Could not load the problems. Check your connection and try again.'),
  ).toBeVisible();
  await page.evaluate(() => sessionStorage.removeItem('qopt.mock.fail'));
  await page.getByRole('button', { name: 'Try again' }).click();
  await expect(page.getByRole('link', { name: 'Visits loaded one pet at a time' })).toBeVisible();
});

test('403: a developer who opens Administration sees "Access denied"', async ({ page }) => {
  await signIn(page, 'developer@example.org', '/admin/users');
  await expect(page.getByRole('heading', { level: 1, name: 'Access denied' })).toBeVisible();
  await expect(page.getByRole('link', { name: 'Administration' })).toHaveCount(0);
});

test('404: an unknown problem and an unknown address show "Page not found"', async ({ page }) => {
  await signIn(page, 'developer@example.org', '/projects/1/problems/999?view=full');
  await expect(page.getByText('This page does not exist or was removed.')).toBeVisible();
  await page.goto('/no-such-page');
  await expect(page.getByRole('heading', { level: 1, name: 'Page not found' })).toBeVisible();
});

test('401: a guest is sent to sign in and returns to the page asked for', async ({ page }) => {
  await page.goto('/projects/1/verifications');
  await expect(page).toHaveURL(/\/sign-in\?next=/);
  await page.getByLabel('E-mail address').fill('developer@example.org');
  await page.getByLabel('Password', { exact: true }).fill('demo');
  await page.getByRole('button', { name: 'Sign in' }).click();
  await expect(page.getByRole('heading', { level: 1, name: 'Verifications' })).toBeVisible();
});
