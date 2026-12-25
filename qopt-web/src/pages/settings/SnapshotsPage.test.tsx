import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import { db } from '@/mocks/db';
import { server } from '@/mocks/server';
import { E, ERR, I, V } from '@/shared/config/messages';
import { renderApp } from '@/test/render';

const snapshotsUrl = '*/api/v1/projects/:projectId/snapshots';

/** The dialog of a server that lists no files: the name is typed. */
async function openAdd(projectId = 1) {
  const user = userEvent.setup();
  server.use(
    http.get(snapshotsUrl, () =>
      HttpResponse.json({ items: db.snapshots[projectId] ?? [], folderConfigured: true, files: [] }),
    ),
  );
  renderApp(`/projects/${projectId}/settings/database-copies`, { as: 'dba@example.org' });
  await screen.findByRole('heading', { level: 1, name: 'Project settings' });
  const buttons = await screen.findAllByRole('button', { name: 'Add database copy' });
  await user.click(buttons[0]!);
  const dialog = screen.getByRole('dialog', { name: 'Add database copy' });
  return { user, dialog, file: within(dialog).getByLabelText('File name') };
}

describe('SnapshotsPage (SCR-12)', () => {
  it('lists the database copies of the project', async () => {
    renderApp('/projects/1/settings/database-copies', { as: 'developer@example.org' });
    const table = await screen.findByRole('table', { name: 'Database copies' });
    expect(within(table).getByText('petclinic-copy.dump')).toBeInTheDocument();
    expect(within(table).getByText('819.2 MB')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Add database copy' })).not.toBeInTheDocument();
  });

  it('shows E-08 for a project without copies', async () => {
    renderApp('/projects/2/settings/database-copies', { as: 'developer@example.org' });
    expect(await screen.findByText(E.E08)).toBeInTheDocument();
  });

  it('shows I-10 and no add action when the folder for copies is not configured', async () => {
    server.use(http.get(snapshotsUrl, () => HttpResponse.json({ items: [], folderConfigured: false })));
    renderApp('/projects/2/settings/database-copies', { as: 'dba@example.org' });
    expect(await screen.findByText(I.I10)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Add database copy' })).not.toBeInTheDocument();
  });

  it('shows ERR-11 when the copies cannot be loaded', async () => {
    server.use(
      http.get(snapshotsUrl, () => HttpResponse.json({ status: 500, code: 'INTERNAL' }, { status: 500 })),
    );
    renderApp('/projects/1/settings/database-copies', { as: 'dba@example.org' });
    expect(await screen.findByText(ERR.ERR11('database copies'))).toBeInTheDocument();
  });

  it('lets a DBA add a copy, which then appears in the list', async () => {
    const { user, dialog, file } = await openAdd(2);
    await user.type(file, 'visits-copy.dump');
    await user.click(within(dialog).getByRole('button', { name: 'Add database copy' }));
    expect(await screen.findByText('Database copy added.')).toBeInTheDocument();
    expect(await screen.findByRole('cell', { name: 'visits-copy.dump' })).toBeInTheDocument();
    expect(db.snapshots[2]?.map((s) => s.fileName)).toEqual(['visits-copy.dump']);
  });

  it('offers the files of the folder that are not added yet', async () => {
    const user = userEvent.setup();
    renderApp('/projects/1/settings/database-copies', { as: 'dba@example.org' });
    await user.click(await screen.findByRole('button', { name: 'Add database copy' }));
    const dialog = screen.getByRole('dialog', { name: 'Add database copy' });
    const file = within(dialog).getByLabelText<HTMLSelectElement>('File');
    expect([...file.options].map((o) => o.text)).toEqual(['Select a file', 'visits-copy.dump']);
    await user.click(within(dialog).getByRole('button', { name: 'Add database copy' }));
    expect(await within(dialog).findByText('Select a file.')).toBeInTheDocument();
    await user.selectOptions(file, 'visits-copy.dump');
    await user.click(within(dialog).getByRole('button', { name: 'Add database copy' }));
    expect(await screen.findByRole('cell', { name: 'visits-copy.dump' })).toBeInTheDocument();
  });

  it('asks for a file name before sending', async () => {
    const { user, dialog } = await openAdd();
    await user.click(within(dialog).getByRole('button', { name: 'Add database copy' }));
    expect(await within(dialog).findByText('Enter the file name.')).toBeInTheDocument();
  });

  it.each([
    ['petclinic-copy.dump', ERR.ERR14('petclinic-copy', 'an earlier date')],
    ['copy.sql', V.V12],
    ['missing-copy.dump', V.V16('missing-copy.dump')],
  ])('shows the error of the specification for "%s"', async (name, text) => {
    const { user, dialog, file } = await openAdd();
    await user.type(file, name);
    await user.click(within(dialog).getByRole('button', { name: 'Add database copy' }));
    expect(await within(dialog).findByText(text)).toBeInTheDocument();
    expect(file).toHaveAttribute('aria-invalid', 'true');
  });

  it('shows ERR-15 for an unsupported PostgreSQL version', async () => {
    server.use(
      http.post(snapshotsUrl, () =>
        HttpResponse.json({ status: 422, code: 'SNAPSHOT_VERSION' }, { status: 422 }),
      ),
    );
    const { user, dialog, file } = await openAdd();
    await user.type(file, 'old.dump');
    await user.click(within(dialog).getByRole('button', { name: 'Add database copy' }));
    expect(await within(dialog).findByText(ERR.ERR15('unknown', '16, 17, 18'))).toBeInTheDocument();
  });

  it('clears the field and the error when the dialog is cancelled', async () => {
    const { user, dialog, file } = await openAdd();
    await user.type(file, 'copy.sql');
    await user.click(within(dialog).getByRole('button', { name: 'Add database copy' }));
    await within(dialog).findByText(V.V12);
    await user.click(within(dialog).getByRole('button', { name: 'Cancel' }));
    await user.click(screen.getAllByRole('button', { name: 'Add database copy' })[0]!);
    const again = screen.getByRole('dialog', { name: 'Add database copy' });
    expect(within(again).getByLabelText('File name')).toHaveValue('');
    expect(within(again).queryByText(V.V12)).not.toBeInTheDocument();
  });
});
