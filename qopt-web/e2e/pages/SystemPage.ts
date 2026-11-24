import type { Locator, Page } from '@playwright/test';

/** SCR-14 system messages: "Access denied" (ERR-17) and "Page not found" (ERR-18). */
export class SystemPage {
  readonly accessDenied: Locator;
  readonly notFound: Locator;
  readonly notFoundText: Locator;
  readonly backToProblems: Locator;

  constructor(readonly page: Page) {
    this.accessDenied = page.getByRole('heading', { level: 1, name: 'Access denied' });
    this.notFound = page.getByRole('heading', { level: 1, name: 'Page not found' });
    this.notFoundText = page.getByText('This page does not exist or was removed.');
    this.backToProblems = page.getByRole('link', { name: 'Back to Problems' });
  }
}
