import type { Locator, Page } from '@playwright/test';

/** SCR-06 problem details, as the detail pane of SCR-05 or as the full page (same content). */
export class ProblemDetails {
  readonly root: Locator;
  readonly title: Locator;
  readonly repeatStrip: Locator;
  readonly openResult: Locator;
  readonly testNow: Locator;
  readonly addToPlan: Locator;
  readonly reject: Locator;
  readonly openFixPlan: Locator;

  private constructor(
    readonly page: Page,
    root: Locator,
    level: 1 | 2,
  ) {
    this.root = root;
    // The headline says what happens in words; the title of the problem names the pane (ADR 0081).
    this.title = root.getByRole('heading', { level }).first();
    this.repeatStrip = root.getByRole('img', { name: /queries; queries .* are the same repeated query/ });
    // One place of every fix (ADR 0107): its test, then the pair "Add to plan" and "Reject".
    this.openResult = root.getByRole('link', { name: 'Details', exact: true }).first();
    this.testNow = root.getByRole('button', { name: 'Test now' }).first();
    this.addToPlan = root.getByRole('button', { name: 'Add to plan' });
    this.reject = root.getByRole('button', { name: 'Reject', exact: true });
    this.openFixPlan = root.getByRole('link', { name: 'Open Fix plan' });
  }

  /** The pane next to the list (wide windows). */
  static pane(page: Page, problemTitle: string): ProblemDetails {
    const root = page.getByRole('complementary', { name: `Details: ${problemTitle}` });
    return new ProblemDetails(page, root, 2);
  }

  /** The full page (direct link with view=full, narrow window). */
  static fullPage(page: Page): ProblemDetails {
    return new ProblemDetails(page, page.locator('main#main'), 1);
  }

  static async gotoFullPage(page: Page, projectId: number, problemId: number) {
    await page.goto(`/projects/${projectId}/problems/${problemId}?view=full`);
    return ProblemDetails.fullPage(page);
  }

  placeInCode(frame: string): Locator {
    return this.root.getByText(frame, { exact: false }).first();
  }
}
