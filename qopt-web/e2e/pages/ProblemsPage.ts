import type { Locator, Page } from '@playwright/test';

/** SCR-05 Problems: filter bar, sortable table, ERR-11 in place of the list. */
export class ProblemsPage {
  readonly heading: Locator;
  readonly table: Locator;
  readonly rows: Locator;
  readonly search: Locator;
  readonly tryAgain: Locator;
  readonly loadError: Locator;

  constructor(readonly page: Page) {
    this.heading = page.getByRole('heading', { level: 1, name: 'Problems' });
    this.table = page.getByRole('table', { name: /Problems/ });
    // The first row is the header.
    this.rows = this.table.locator('tr[data-problem-id]');
    this.search = page.getByRole('searchbox', { name: 'Search problems' });
    this.tryAgain = page.getByRole('button', { name: 'Try again' });
    this.loadError = page.getByText('Could not load the problems. Check your connection and try again.');
  }

  async goto(projectId = 1, query = ''): Promise<void> {
    await this.page.goto(`/projects/${projectId}/problems${query}`);
  }

  /** Endpoint, Type and Period are behind "Filters" (ADR 0100). */
  async openFilters(): Promise<void> {
    await this.page.getByRole('button', { name: /^Filters/ }).click();
  }

  /** Endpoint, Type or Period; the status is a segment in the page header. */
  async filter(label: 'Endpoint' | 'Type' | 'Period', value: string): Promise<void> {
    await this.openFilters();
    if (label === 'Endpoint') await this.page.getByRole('checkbox', { name: value, exact: true }).click();
    else await this.page.getByLabel(label, { exact: true }).selectOption(value);
    await this.page.keyboard.press('Escape');
  }

  problemLink(title: string): Locator {
    return this.page.getByRole('link', { name: title });
  }

  async openProblem(title: string): Promise<void> {
    await this.problemLink(title).click();
  }
}
