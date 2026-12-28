import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import { db } from '@/mocks/db';
import { server } from '@/mocks/server';
import { C, E, ERR } from '@/shared/config/messages';
import { renderApp } from '@/test/render';

const projectsUrl = '*/api/v1/projects';

describe('ProjectsList (SCR-02, SC1.2)', () => {
  it('lists the projects with their open problems and the next thing to do', async () => {
    renderApp('/projects', { as: 'developer@example.org' });
    const table = await screen.findByRole('table', { name: 'Projects' });
    const rows = within(table).getAllByRole('row').slice(1);
    expect(rows).toHaveLength(db.projects.length);
    db.projects.forEach((p, i) => {
      expect(within(rows[i]!).getByRole('link', { name: p.name })).toHaveAttribute(
        'href',
        `/projects/${p.id}/problems`,
      );
    });
    const next = (name: string) =>
      within(within(table).getByRole('link', { name }).closest('tr')!).getAllByRole('link')[1];
    expect(next('Spring PetClinic')).toHaveTextContent('Choose fixes');
    expect(next('Visits Service')).toHaveTextContent('Check the connection');
    expect(next('Billing API')).toHaveTextContent('Connect the application');
  });

  it('opens the problems of a project when its row is clicked', async () => {
    const user = userEvent.setup();
    renderApp('/projects', { as: 'developer@example.org' });
    const row = (await screen.findByRole('link', { name: 'Visits Service' })).closest('tr')!;
    await user.click(within(row).getAllByRole('cell')[1]!);
    await waitFor(() => expect(window.location.pathname).toBe('/projects/2/problems'));
  });

  it('lists own projects and those the user is a member of (ADR 0073)', async () => {
    db.projects[0]!.ownerId = 1;
    db.projects[0]!.members = [];
    db.projects[1]!.members = [];
    renderApp('/projects', { as: 'developer@example.org' });
    const table = await screen.findByRole('table', { name: 'Projects' });
    expect(
      within(table)
        .getAllByRole('row')
        .slice(1)
        .map((row) => within(row).getAllByRole('link')[0]!.textContent),
    ).toEqual(['Spring PetClinic', 'Billing API']);
  });

  it('shows a new user E-01 with the register action', async () => {
    db.projects.forEach((p) => (p.members = []));
    renderApp('/projects', { as: 'developer@example.org' });
    expect(await screen.findByText(E.E01)).toBeInTheDocument();
    expect(screen.getAllByRole('button', { name: 'Register project' })).toHaveLength(2);
  });

  it('shows ERR-11 when the projects cannot be loaded', async () => {
    server.use(
      http.get(projectsUrl, () => HttpResponse.json({ status: 503, code: 'INTERNAL' }, { status: 503 })),
    );
    renderApp('/projects', { as: 'developer@example.org' });
    expect(await screen.findByText(ERR.ERR11('projects'))).toBeInTheDocument();
  });

  it('moves between the Administration tabs with the arrow keys', async () => {
    const user = userEvent.setup();
    renderApp('/admin/projects', { as: 'admin@example.org' });
    const tabs = await screen.findByRole('navigation', { name: 'Administration' });
    const projects = within(tabs).getByRole('link', { name: 'Projects' });
    projects.focus();
    await user.keyboard('{ArrowRight}');
    expect(within(tabs).getByRole('link', { name: 'Assistant' })).toHaveFocus();
    await user.keyboard('{ArrowRight}');
    expect(within(tabs).getByRole('link', { name: 'Users' })).toHaveFocus();
    await user.keyboard('{ArrowLeft}');
    expect(within(tabs).getByRole('link', { name: 'Assistant' })).toHaveFocus();
    await user.keyboard('{ArrowLeft}');
    expect(projects).toHaveFocus();
  });
});

describe('Register project (SCR-03, SC1.3-SC1.5)', () => {
  async function openDialog() {
    const user = userEvent.setup();
    renderApp('/projects', { as: 'admin@example.org' });
    await user.click(await screen.findByRole('button', { name: 'Register project' }));
    const dialog = screen.getByRole('dialog', { name: 'Register project' });
    return { user, dialog, name: within(dialog).getByLabelText('Project name') };
  }

  it('registers, copies the key (S-01) and continues to the connection steps', async () => {
    const { user, dialog, name } = await openDialog();
    await user.type(name, 'Owners Service');
    await user.click(within(dialog).getByRole('button', { name: 'Register' }));
    const done = await screen.findByRole('dialog', { name: 'Project registered' });
    const key = within(done).getByLabelText<HTMLInputElement>('Access key').value;
    await user.click(within(done).getByRole('button', { name: 'Copy' }));
    expect(await screen.findByText('Access key copied.')).toBeInTheDocument();
    expect(await navigator.clipboard.readText()).toBe(key);
    expect(within(done).getByRole('button', { name: 'Copied' })).toBeInTheDocument();
    expect(within(done).getByLabelText('Copy settings for application.properties')).toBeInTheDocument();

    await user.click(within(done).getByRole('button', { name: 'Continue to connection steps' }));
    const created = db.projects.find((p) => p.name === 'Owners Service')!;
    await waitFor(() => expect(window.location.pathname).toBe(`/projects/${created.id}/settings/connection`));
  });

  it('asks C-01 when closing without copying and closes on "Close anyway"', async () => {
    const { user, dialog, name } = await openDialog();
    await user.type(name, 'Owners Service');
    await user.click(within(dialog).getByRole('button', { name: 'Register' }));
    const done = await screen.findByRole('dialog', { name: 'Project registered' });
    await user.click(within(done).getByRole('button', { name: 'Close' }));
    const confirm = screen.getByRole('dialog', { name: 'Close without copying?' });
    expect(confirm).toHaveTextContent(C.C01.text);
    await user.click(within(confirm).getByRole('button', { name: 'Go back' }));
    expect(screen.getByRole('dialog', { name: 'Project registered' })).toBeInTheDocument();
    await user.click(within(done).getByRole('button', { name: 'Close' }));
    await user.click(
      within(screen.getByRole('dialog', { name: 'Close without copying?' })).getByRole('button', {
        name: 'Close anyway',
      }),
    );
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    // The new project is in the list after the dialog closes.
    expect(await screen.findByRole('link', { name: 'Owners Service' })).toBeInTheDocument();
  });

  it('closes without a question once the key was copied', async () => {
    const { user, dialog, name } = await openDialog();
    await user.type(name, 'Owners Service');
    await user.click(within(dialog).getByRole('button', { name: 'Register' }));
    const done = await screen.findByRole('dialog', { name: 'Project registered' });
    await user.click(within(done).getByRole('button', { name: 'Copy' }));
    await user.click(within(done).getByRole('button', { name: 'Close' }));
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
  });

  it('shows ERR-04 when the browser blocks the clipboard', async () => {
    const { user, dialog, name } = await openDialog();
    await user.type(name, 'Owners Service');
    await user.click(within(dialog).getByRole('button', { name: 'Register' }));
    const done = await screen.findByRole('dialog', { name: 'Project registered' });
    const original = navigator.clipboard.writeText.bind(navigator.clipboard);
    navigator.clipboard.writeText = () => Promise.reject(new Error('blocked'));
    try {
      await user.click(within(done).getByRole('button', { name: 'Copy' }));
      expect(await screen.findByText(ERR.ERR04)).toBeInTheDocument();
      expect(within(done).getByRole('button', { name: 'Copy' })).toBeInTheDocument();
    } finally {
      navigator.clipboard.writeText = original;
    }
  });

  it('closes the empty form with Cancel', async () => {
    const { user, dialog } = await openDialog();
    await user.click(within(dialog).getByRole('button', { name: 'Cancel' }));
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
  });

  it.each([
    [
      422,
      { code: 'VALIDATION_FAILED', fieldErrors: [{ field: 'name', code: 'TOO_LONG' }] },
      'Use at most 100 characters. Now: 14.',
    ],
    [
      422,
      { code: 'VALIDATION_FAILED', fieldErrors: [{ field: 'name', code: 'REQUIRED' }] },
      'Enter a project name.',
    ],
    [403, { code: 'FORBIDDEN' }, ERR.ERR17],
    [500, { code: 'INTERNAL', reference: 'X-9' }, ERR.ERR19('X-9')],
  ])('shows the server answer %s in the form', async (status, body, text) => {
    server.use(http.post(projectsUrl, () => HttpResponse.json({ status, ...body }, { status })));
    const { user, dialog, name } = await openDialog();
    await user.type(name, 'Owners Service');
    await user.click(within(dialog).getByRole('button', { name: 'Register' }));
    expect(await within(dialog).findByText(text)).toBeInTheDocument();
  });

  it('shows ERR-13 in the form when the platform cannot be reached', async () => {
    server.use(http.post(projectsUrl, () => HttpResponse.error()));
    const { user, dialog, name } = await openDialog();
    await user.type(name, 'Owners Service');
    await user.click(within(dialog).getByRole('button', { name: 'Register' }));
    expect(await within(dialog).findByText(ERR.ERR13)).toBeInTheDocument();
  });
});
