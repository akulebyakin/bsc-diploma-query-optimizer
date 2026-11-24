import type { Locator, Page } from '@playwright/test';

/** Signed-in layout of every page (5.1): sections (sidebar, rail or tab bar), project switcher, account menu, title. */
export class AppShell {
  readonly main: Locator;
  readonly sections: Locator;
  readonly projectSwitcher: Locator;
  readonly accountMenu: Locator;

  constructor(readonly page: Page) {
    this.main = page.locator('main#main');
    this.sections = page.getByRole('navigation', { name: 'Sections' });
    this.projectSwitcher = page.getByRole('button', { name: /Project/ });
    this.accountMenu = page.getByRole('button', { name: /Account menu/ });
  }

  /** The one h1 of the current page. */
  title(name: string | RegExp): Locator {
    return this.page.getByRole('heading', { level: 1, name });
  }

  section(name: string): Locator {
    return this.sections.getByRole('link', { name });
  }

  async openSection(name: string): Promise<void> {
    await this.section(name).click();
  }

  async openAllProjects(): Promise<void> {
    await this.projectSwitcher.click();
    await this.page.getByRole('link', { name: 'All projects' }).click();
  }

  async signOut(): Promise<void> {
    await this.accountMenu.click();
    await this.page.getByRole('button', { name: 'Sign out' }).click();
  }

  /** A toast or another message somewhere on the page. */
  message(text: string): Locator {
    return this.page.getByText(text);
  }
}
