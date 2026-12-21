import { expect, type Page } from '@playwright/test';
import { AppShell } from '../../pages';
import { systemEnv } from './env';

const appOrigin = new URL(systemEnv.baseUrl).origin;

/**
 * Sign-in through the real Keycloak login page (theme qopt, ADR 0019): SCR-01 "Continue to sign in" leaves the
 * application for /oauth2/authorization/keycloak, Keycloak shows its form, and qopt-api returns the browser to the
 * application. An account with a temporary password (the first administrator, a user added on SCR-13) is asked for a
 * new one first; the replacement is set then.
 *
 * @returns the password the account has afterwards
 */
export async function signInThroughKeycloak(
  page: Page,
  email: string,
  password: string,
  replacement: string,
): Promise<string> {
  await page.goto('/sign-in');
  await expect(page.getByRole('heading', { level: 1, name: 'Sign in' })).toBeVisible();
  await page.getByRole('link', { name: 'Continue to sign in' }).click();

  // Keycloak's login page, on Keycloak's own origin
  const login = page.locator('#kc-form-login');
  await expect(login).toBeVisible();
  expect(new URL(page.url()).origin).not.toBe(appOrigin);
  await expect(page).toHaveTitle(/Query Optimizer/);
  await page.locator('#username').fill(email);
  await page.locator('#password').fill(password);
  await page.locator('#kc-login').click();

  const update = page.locator('#kc-passwd-update-form');
  await expect
    .poll(async () => (await update.isVisible()) || new URL(page.url()).origin === appOrigin, {
      message: 'Keycloak neither asked for a new password nor returned to the application',
    })
    .toBe(true);
  let current = password;
  if (await update.isVisible()) {
    await page.locator('#password-new').fill(replacement);
    await page.locator('#password-confirm').fill(replacement);
    await update.locator('[type=submit]').first().click();
    current = replacement;
  }
  await page.waitForURL((url) => url.origin === appOrigin);
  await expect(new AppShell(page).main).toBeVisible();
  // The first-visit tour (ADR 0057) opens for an account new to this browser; the scenario does not need it.
  await page
    .getByRole('button', { name: 'Skip tour' })
    .click({ timeout: 5_000 })
    .catch(() => undefined);
  return current;
}
