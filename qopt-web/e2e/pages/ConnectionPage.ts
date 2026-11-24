import type { Locator, Page } from '@playwright/test';

/** SCR-04 Project settings > Connection: setup steps and the connection status. */
export class ConnectionPage {
  readonly heading: Locator;
  readonly openProblems: Locator;

  constructor(readonly page: Page) {
    this.heading = page.getByRole('heading', { level: 1, name: 'Project settings' });
    this.openProblems = page.getByRole('link', { name: 'Open problems' });
  }

  async goto(projectId: number): Promise<void> {
    await this.page.goto(`/projects/${projectId}/settings/connection`);
  }

  waitingFor(projectName: string): Locator {
    return this.page.getByText(new RegExp(`Waiting for the first queries from ${projectName}`));
  }

  /** S-03 "First queries received: ..." */
  firstQueries(queries: string, endpoints: number): Locator {
    return this.page.getByText(
      `First queries received: ${queries} queries from ${endpoints} endpoints. Values inside queries are hidden.`,
    );
  }
}
