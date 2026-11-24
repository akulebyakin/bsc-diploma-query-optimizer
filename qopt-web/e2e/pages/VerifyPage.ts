import type { Locator, Page } from '@playwright/test';

/** SCR-07 Verify suggestion: workload, database copy, runs per variant. */
export class VerifyPage {
  readonly heading: Locator;
  readonly workload: Locator;
  readonly databaseCopy: Locator;
  readonly runs: Locator;
  readonly moreRuns: Locator;
  readonly fewerRuns: Locator;
  readonly start: Locator;

  constructor(readonly page: Page) {
    this.heading = page.getByRole('heading', { level: 1, name: 'Verify suggestion' });
    this.workload = page.getByLabel('Workload');
    this.databaseCopy = page.getByLabel('Database copy');
    this.runs = page.getByRole('spinbutton', { name: 'Runs per variant' });
    this.moreRuns = page.getByRole('button', { name: 'More runs' });
    this.fewerRuns = page.getByRole('button', { name: 'Fewer runs' });
    this.start = page.getByRole('button', { name: 'Start verification' });
  }

  async setRuns(value: string): Promise<void> {
    await this.runs.fill(value);
    await this.runs.blur();
  }

  message(text: string): Locator {
    return this.page.getByText(text);
  }
}
