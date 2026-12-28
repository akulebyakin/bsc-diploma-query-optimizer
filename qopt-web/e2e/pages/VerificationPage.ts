import { expect, type Locator, type Page } from '@playwright/test';

/** SCR-08 progress and SCR-09 result of one verification, with the decision panel of SC3. */
export class VerificationPage {
  /** The answer block; the page's h1 is the name of the fix. */
  readonly answer: Locator;
  readonly progressHeading: Locator;
  readonly summary: Locator;
  readonly decision: Locator;
  readonly accept: Locator;
  readonly reject: Locator;
  readonly reopen: Locator;
  readonly history: Locator;
  readonly runsChart: Locator;
  readonly measuredRuns: Locator;
  readonly currentStep: Locator;

  constructor(readonly page: Page) {
    this.answer = page.getByRole('region', { name: 'Summary' });
    this.progressHeading = page.getByRole('heading', { level: 1, name: 'Verification progress' });
    this.summary = page
      .getByRole('region', { name: 'Summary' })
      .or(page.getByRole('region', { name: 'Decision' }));
    this.decision = page.getByRole('region', { name: 'Decision' });
    this.accept = this.decision.getByRole('button', { name: 'Accept' });
    this.reject = this.decision.getByRole('button', { name: 'Reject' });
    this.reopen = this.decision.getByRole('button', { name: 'Reopen' });
    this.history = page.getByRole('list', { name: 'History' });
    this.runsChart = page.getByRole('group', { name: /runs before the change, median/ });
    this.measuredRuns = page.getByRole('table', { name: /Measured runs/ });
    this.currentStep = page.locator('span', { hasText: /Step \d of 4/ });
  }

  async goto(projectId: number, verificationId: number): Promise<void> {
    await this.page.goto(`/projects/${projectId}/verifications/${verificationId}`);
  }

  /** Text in the answer (verdict, speedup, range) or the decision bar (status chip). */
  inSummary(text: string): Locator {
    return this.summary.getByText(text, { exact: true }).first();
  }

  async showEvidence(name: 'Numbers' | 'What changed' | 'Conditions' | 'History'): Promise<void> {
    await this.page.getByRole('tab', { name }).click();
  }

  async showMeasuredRuns(): Promise<void> {
    await this.page.locator('summary', { hasText: 'Measured runs' }).click();
  }

  async acceptWithNote(note: string): Promise<void> {
    await this.accept.click();
    const dialog = this.page.getByRole('dialog', { name: 'Accept this suggestion?' });
    await dialog.getByLabel('Note (optional)').fill(note);
    await dialog.getByRole('button', { name: 'Accept' }).click();
  }

  /** Opens "Reject" and submits the reason; returns the dialog, which stays open on a validation error. */
  async rejectWithReason(reason: string): Promise<Locator> {
    const dialog = this.page.getByRole('dialog', { name: 'Reject this suggestion?' });
    if (!(await dialog.isVisible())) await this.reject.click();
    await expect(dialog).toBeVisible();
    await dialog.getByLabel('Reason').fill(reason);
    await dialog.getByRole('button', { name: 'Reject' }).click();
    return dialog;
  }

  async reopenDecision(): Promise<void> {
    await this.reopen.click();
    await this.page
      .getByRole('dialog', { name: 'Reopen the decision?' })
      .getByRole('button', { name: 'Reopen' })
      .click();
  }
}
