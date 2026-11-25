import { expect, type Locator, type Page } from '@playwright/test';
import { AppShell } from './AppShell';

/** Demo accounts of the mock API (src/mocks/data.ts); every one uses the public demo password. */
export const accounts = {
  developer: 'developer@example.org',
  techLead: 'tech.lead@example.org',
  dba: 'dba@example.org',
  admin: 'admin@example.org',
  deactivated: 'former@example.org',
} as const;
export type Account = keyof typeof accounts;
export const DEMO_PASSWORD = 'demo';

/**
 * SCR-01 Sign in and, behind "Continue to sign in", the demo stand-in for the Keycloak login page (ADR 0019): the
 * end-to-end tests run on the demo build, where the e-mail and password are entered on /demo-sign-in.
 */
export class SignInPage {
  readonly heading: Locator;
  readonly continue: Locator;
  readonly demoHeading: Locator;
  readonly email: Locator;
  readonly password: Locator;
  readonly submit: Locator;
  readonly alert: Locator;

  constructor(readonly page: Page) {
    this.heading = page.getByRole('heading', { level: 1, name: 'Sign in' });
    this.continue = page.getByRole('link', { name: 'Continue to sign in' });
    this.demoHeading = page.getByRole('heading', { level: 1, name: 'Demo sign-in' });
    this.email = page.getByLabel('E-mail address');
    this.password = page.getByLabel('Password', { exact: true });
    this.submit = page.getByRole('button', { name: 'Sign in' });
    this.alert = page.getByRole('alert');
  }

  async goto(next?: string): Promise<void> {
    await this.page.goto(next ? `/sign-in?next=${encodeURIComponent(next)}` : '/sign-in');
    await expect(this.heading).toBeVisible();
  }

  /** From SCR-01: continues to the demo sign-in page and submits the account there. */
  async signIn(email: string, password: string = DEMO_PASSWORD): Promise<void> {
    await this.continue.click();
    await expect(this.demoHeading).toBeVisible();
    await this.email.fill(email);
    await this.password.fill(password);
    await this.submit.click();
  }

  /** Signs in from a fresh page with a demo account and waits for the signed-in layout. */
  static async as(page: Page, account: Account, next?: string): Promise<AppShell> {
    const signIn = new SignInPage(page);
    await signIn.goto(next);
    await signIn.signIn(accounts[account]);
    const shell = new AppShell(page);
    await expect(shell.main).toBeVisible();
    return shell;
  }
}
