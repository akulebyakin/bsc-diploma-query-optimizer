import { expect, type Locator, type Page } from '@playwright/test';

/** SCR-08 progress and SCR-09 result of one verification, with the pair "Add to plan" and "Reject" (ADR 0107). */
export class VerificationPage {
  /** The answer block; the page's h1 is the name of the fix. */
  readonly answer: Locator;
  readonly addToPlan: Locator;
  readonly openFixPlan: Locator;
  readonly reject: Locator;
  readonly history: Locator;
  readonly runsChart: Locator;
  readonly measuredRuns: Locator;
  readonly currentStep: Locator;

  constructor(readonly page: Page) {
    this.answer = page.getByRole('region', { name: 'Summary' });
    this.addToPlan = page.getByRole('button', { name: 'Add to plan' });
    this.openFixPlan = page.getByRole('main').getByRole('link', { name: 'Open Fix plan' });
    this.reject = page.getByRole('button', { name: 'Reject', exact: true });
    this.history = page.getByRole('list', { name: 'History' });
    this.runsChart = page.getByRole('group', { name: /runs before the change, median/ });
    this.measuredRuns = page.getByRole('table', { name: /Measured runs/ });
    this.currentStep = page.locator('span', { hasText: /Step \d of 4/ });
  }

  async goto(projectId: number, verificationId: number): Promise<void> {
    await this.page.goto(`/projects/${projectId}/verifications/${verificationId}`);
  }

  /** Text in the answer (verdict, speedup). */
  inSummary(text: string): Locator {
    return this.answer.getByText(text, { exact: true }).first();
  }

  async showEvidence(name: 'Numbers' | 'What changed' | 'Conditions' | 'History'): Promise<void> {
    await this.page.getByRole('tab', { name }).click();
  }

  async showMeasuredRuns(): Promise<void> {
    await this.page.locator('summary', { hasText: 'Measured runs' }).click();
  }

  /** Opens "Reject" and submits the reason; returns the dialog, which stays open on a validation error. */
  async rejectWithReason(reason: string): Promise<Locator> {
    const dialog = this.page.getByRole('dialog', { name: 'Reject this problem?' });
    if (!(await dialog.isVisible())) await this.reject.click();
    await expect(dialog).toBeVisible();
    await dialog.getByLabel('Reason').fill(reason);
    await dialog.getByRole('button', { name: 'Reject' }).click();
    return dialog;
  }
}
