import type { Locator, Page } from '@playwright/test';

/** SCR-10 Suggestions: the tech lead's queue of decisions (SC3.1). */
export class SuggestionsPage {
  readonly heading: Locator;
  readonly table: Locator;
  readonly rows: Locator;

  constructor(readonly page: Page) {
    this.heading = page.getByRole('heading', { level: 1, name: 'Suggestions' });
    this.table = page.getByRole('table', { name: 'Suggestions' });
    this.rows = this.table.getByRole('row').filter({ has: page.getByRole('cell') });
  }

  async goto(projectId = 1): Promise<void> {
    await this.page.goto(`/projects/${projectId}/suggestions`);
  }

  /** Status filter by its visible label, e.g. "Tested". */
  async filterStatus(label: string): Promise<void> {
    // The status pipeline above the table is the status filter (ADR 0061): each count is a toggle button.
    await this.page
      .getByRole('group', { name: 'Status' })
      .getByRole('button', { name: new RegExp(`^\\d+ ${label}$`) })
      .click();
  }

  async open(title: string): Promise<void> {
    await this.table.getByRole('link', { name: title }).click();
  }
}
