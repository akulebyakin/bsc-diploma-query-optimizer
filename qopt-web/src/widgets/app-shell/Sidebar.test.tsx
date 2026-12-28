import { screen, waitFor, within } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { useSessionStore } from '@/entities/session';
import { renderApp } from '@/test/render';

const current = (menu: HTMLElement) =>
  within(menu)
    .getAllByRole('link')
    .filter((link) => link.classList.contains('active') || link.hasAttribute('aria-current'))
    .map((link) => link.textContent);

async function sections() {
  return (await screen.findAllByRole('navigation', { name: 'Sections' }))[0]!;
}

describe('Main menu (3.2)', () => {
  it('marks the open section', async () => {
    renderApp('/projects/1/fix-plan', { as: 'developer@example.org' });
    const menu = await sections();
    expect(current(menu)).toHaveLength(1);
    expect(current(menu)[0]).toMatch(/^Fix plan/);
  });

  it('marks Problems on the page of a test, which has no item of its own', async () => {
    renderApp('/projects/1/verifications/301', { as: 'developer@example.org' });
    const menu = await sections();
    expect(current(menu)).toHaveLength(1);
    expect(current(menu)[0]).toMatch(/^Problems/);
  });

  it('marks no section on the project list while no project is chosen', async () => {
    renderApp('/projects', { as: 'developer@example.org' });
    await sections();
    const user = useSessionStore.getState().user!;
    useSessionStore.getState().setUser({ ...user, lastProjectId: null });
    const problems = await waitFor(async () => {
      const link = within(await sections()).getByRole('link', { name: /^Problems/ });
      expect(link).toHaveAttribute('href', '/projects');
      return link;
    });
    expect(problems).not.toHaveClass('active');
    expect(current(await sections())).toEqual([]);
  });
});
