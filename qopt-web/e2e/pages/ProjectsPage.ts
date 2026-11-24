import { expect, type Locator, type Page } from '@playwright/test';

/** SCR-03 Register project: state "form", then state "access key". */
export class RegisterProjectDialog {
  readonly form: Locator;
  readonly name: Locator;
  readonly register: Locator;
  readonly keyDialog: Locator;
  readonly accessKey: Locator;
  readonly copy: Locator;
  readonly copied: Locator;
  readonly continueButton: Locator;

  constructor(readonly page: Page) {
    this.form = page.getByRole('dialog', { name: 'Register project' });
    this.name = this.form.getByLabel('Project name');
    this.register = this.form.getByRole('button', { name: 'Register' });
    this.keyDialog = page.getByRole('dialog', { name: 'Project registered' });
    this.accessKey = this.keyDialog.getByLabel('Access key');
    this.copy = this.keyDialog.getByRole('button', { name: 'Copy', exact: true });
    this.copied = this.keyDialog.getByRole('button', { name: 'Copied' });
    this.continueButton = this.keyDialog.getByRole('button', { name: 'Continue to connection steps' });
  }

  async submit(name?: string): Promise<void> {
    if (name !== undefined) await this.name.fill(name);
    await this.register.click();
  }

  fieldError(text: string): Locator {
    return this.form.getByText(text);
  }
}

/** SCR-02 Projects. */
export class ProjectsPage {
  readonly heading: Locator;
  readonly registerButton: Locator;
  readonly table: Locator;

  constructor(readonly page: Page) {
    this.heading = page.getByRole('heading', { level: 1, name: 'Projects' });
    this.registerButton = page.getByRole('button', { name: 'Register project' });
    this.table = page.getByRole('table', { name: 'Projects' });
  }

  async openRegisterDialog(): Promise<RegisterProjectDialog> {
    await this.registerButton.click();
    const dialog = new RegisterProjectDialog(this.page);
    await expect(dialog.form).toBeVisible();
    return dialog;
  }
}
