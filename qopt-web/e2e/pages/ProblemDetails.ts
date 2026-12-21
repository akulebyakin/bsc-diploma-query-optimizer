import type { Locator, Page } from '@playwright/test';

/** SCR-06 problem details, as the detail pane of SCR-05 or as the full page (same content). */
export class ProblemDetails {
  readonly root: Locator;
  readonly title: Locator;
  readonly repeatStrip: Locator;
  readonly openResult: Locator;
  readonly verify: Locator;

  private constructor(
    readonly page: Page,
    root: Locator,
    level: 1 | 2,
    problemTitle: string,
  ) {
    this.root = root;
    this.title = root.getByRole('heading', { level, name: problemTitle });
    this.repeatStrip = root.getByRole('img', { name: /queries; queries .* are the same repeated query/ });
    // A tested suggestion's name links to its result (ADR 0061).
    this.openResult = root.getByRole('article').getByRole('heading').getByRole('link').first();
    this.verify = root.getByRole('link', { name: 'Verify', exact: true });
  }

  /** The pane next to the list (wide windows). */
  static pane(page: Page, problemTitle: string): ProblemDetails {
    const root = page.getByRole('complementary', { name: `Details: ${problemTitle}` });
    return new ProblemDetails(page, root, 2, problemTitle);
  }

  /** The full page (direct link with view=full, narrow window). */
  static fullPage(page: Page, problemTitle: string): ProblemDetails {
    return new ProblemDetails(page, page.locator('main#main'), 1, problemTitle);
  }

  static async gotoFullPage(page: Page, projectId: number, problemId: number, problemTitle: string) {
    await page.goto(`/projects/${projectId}/problems/${problemId}?view=full`);
    return ProblemDetails.fullPage(page, problemTitle);
  }

  placeInCode(frame: string): Locator {
    return this.root.getByText(frame, { exact: false }).first();
  }
}
