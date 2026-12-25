import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { db } from '@/mocks/db';
import { renderApp } from '@/test/render';

function addProjects(...names: string[]) {
  names.forEach((name, i) => db.projects.push({ ...db.projects[2]!, id: 10 + i, name }));
}

async function openSwitcher() {
  const user = userEvent.setup();
  renderApp('/projects/1/suggestions', { as: 'developer@example.org' });
  const trigger = await screen.findByRole('button', { name: /Project/ });
  await waitFor(() => expect(trigger).toHaveTextContent('Spring PetClinic'));
  await user.click(trigger);
  return { user, trigger, menu: document.getElementById(trigger.getAttribute('aria-controls')!)! };
}

describe('ProjectSwitcher (3.2)', () => {
  it('lists the projects, marks the current one and links to "All projects"', async () => {
    const { menu } = await openSwitcher();
    const links = within(menu).getAllByRole('link');
    expect(links.map((l) => l.textContent)).toEqual([...db.projects.map((p) => p.name), 'All projects']);
    expect(within(menu).getByRole('link', { name: 'Spring PetClinic' })).toHaveAttribute(
      'aria-current',
      'true',
    );
    expect(within(menu).getByRole('link', { name: 'Billing API' })).toHaveAttribute(
      'href',
      '/projects/3/suggestions',
    );
    expect(within(menu).queryByRole('textbox', { name: 'Search projects' })).not.toBeInTheDocument();
  });

  it('offers a search from five projects on and filters by name', async () => {
    addProjects('Owners Service', 'Vets Service');
    const { user, menu } = await openSwitcher();
    await user.type(within(menu).getByRole('textbox', { name: 'Search projects' }), 'service');
    expect(
      within(menu)
        .getAllByRole('link')
        .map((l) => l.textContent),
    ).toEqual(['Visits Service', 'Owners Service', 'Vets Service', 'All projects']);
  });

  it('closes on Escape with the focus back on its button, and on a click outside', async () => {
    const { user, trigger } = await openSwitcher();
    await user.keyboard('{Escape}');
    expect(trigger).toHaveAttribute('aria-expanded', 'false');
    expect(trigger).toHaveFocus();
    await user.click(trigger);
    expect(trigger).toHaveAttribute('aria-expanded', 'true');
    await user.click(screen.getByRole('heading', { level: 1, name: 'Suggestions' }));
    expect(trigger).toHaveAttribute('aria-expanded', 'false');
  });

  it('opens the Live page from the connection state under the name (ADR 0076)', async () => {
    const { user, trigger } = await openSwitcher();
    await user.click(trigger);
    await user.click(screen.getByRole('link', { name: 'Live, open the Live page' }));
    expect(await screen.findByRole('heading', { level: 1, name: 'Live' })).toBeInTheDocument();
  });

  it('opens the projects list from "All projects"', async () => {
    const { user, menu } = await openSwitcher();
    await user.click(within(menu).getByRole('link', { name: 'All projects' }));
    expect(await screen.findByRole('heading', { level: 1, name: 'Projects' })).toBeInTheDocument();
  });
});
