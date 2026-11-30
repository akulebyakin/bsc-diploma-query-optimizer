import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import { db } from '@/mocks/db';
import { server } from '@/mocks/server';
import { C, ERR, I, V } from '@/shared/config/messages';
import { renderApp } from '@/test/render';

const usersUrl = '*/api/v1/users';

async function openUsers() {
  const user = userEvent.setup();
  renderApp('/admin/users', { as: 'admin@example.org' });
  const table = await screen.findByRole('table', { name: 'Users' });
  return { user, table };
}

async function openAdd() {
  const { user } = await openUsers();
  await user.click(screen.getByRole('button', { name: 'Add user' }));
  const dialog = screen.getByRole('dialog', { name: 'Add user' });
  return { user, dialog };
}

describe('UsersPage (SCR-13)', () => {
  it('lists every user with full name, roles and state for the administrator', async () => {
    const { table } = await openUsers();
    const rows = within(table).getAllByRole('row').slice(1);
    expect(rows).toHaveLength(db.users.length);
    const former = rows.find((r) => r.textContent.includes('former@example.org'))!;
    expect(former).toHaveTextContent('Deactivated');
    expect(within(former).queryByRole('button', { name: 'Deactivate' })).not.toBeInTheDocument();
  });

  it('does not let the administrator deactivate their own account (I-09)', async () => {
    const { table } = await openUsers();
    const own = within(table)
      .getAllByRole('row')
      .find((r) => r.textContent.includes('admin@example.org'))!;
    const button = within(own).getByRole('button', { name: 'Deactivate' });
    expect(button).toBeDisabled();
    expect(within(own).getByText(I.I09)).toBeInTheDocument();
  });

  it('deactivates another user after C-05', async () => {
    const { user, table } = await openUsers();
    const row = within(table)
      .getAllByRole('row')
      .find((r) => r.textContent.includes('dba@example.org'))!;
    await user.click(within(row).getByRole('button', { name: 'Deactivate' }));
    const confirm = screen.getByRole('dialog', { name: 'Deactivate this user?' });
    expect(confirm).toHaveTextContent(C.C05.text);
    await user.click(within(confirm).getByRole('button', { name: 'Deactivate' }));
    expect(await screen.findByText('User deactivated.')).toBeInTheDocument();
    expect(await within(row).findByText('Deactivated')).toBeInTheDocument();
    expect(db.users.find((u) => u.email === 'dba@example.org')?.active).toBe(false);
  });

  it('keeps the user active when C-05 is cancelled', async () => {
    const { user, table } = await openUsers();
    const row = within(table)
      .getAllByRole('row')
      .find((r) => r.textContent.includes('dba@example.org'))!;
    await user.click(within(row).getByRole('button', { name: 'Deactivate' }));
    await user.click(screen.getByRole('button', { name: 'Cancel' }));
    expect(db.users.find((u) => u.email === 'dba@example.org')?.active).toBe(true);
  });

  it('changes the roles of another user, preselected with the current ones (ADR 0038)', async () => {
    const { user, table } = await openUsers();
    const row = within(table)
      .getAllByRole('row')
      .find((r) => r.textContent.includes('dba@example.org'))!;
    await user.click(within(row).getByRole('button', { name: /^Change roles of/ }));
    const dialog = screen.getByRole('dialog', { name: /^Change roles of/ });
    expect(within(dialog).getByRole('checkbox', { name: 'DBA' })).toBeChecked();
    expect(dialog).toHaveTextContent(I.I14);
    await user.click(within(dialog).getByRole('checkbox', { name: 'Tech lead' }));
    await user.click(within(dialog).getByRole('button', { name: 'Save roles' }));
    expect(await screen.findByText('Roles changed.')).toBeInTheDocument();
    expect(db.users.find((u) => u.email === 'dba@example.org')?.roles).toEqual(
      expect.arrayContaining(['DBA', 'TECH_LEAD']),
    );
  });

  it('asks for at least one role (V-14) and keeps Administrator on the own account (I-13)', async () => {
    const { user, table } = await openUsers();
    const own = within(table)
      .getAllByRole('row')
      .find((r) => r.textContent.includes('admin@example.org'))!;
    await user.click(within(own).getByRole('button', { name: /^Change roles of/ }));
    const dialog = screen.getByRole('dialog', { name: /^Change roles of/ });
    expect(dialog).toHaveTextContent(I.I13);
    await user.click(within(dialog).getByRole('checkbox', { name: 'Administrator' }));
    await user.click(within(dialog).getByRole('button', { name: 'Save roles' }));
    expect(await within(dialog).findByText(V.V14)).toBeInTheDocument();
    await user.click(within(dialog).getByRole('checkbox', { name: 'DBA' }));
    await user.click(within(dialog).getByRole('button', { name: 'Save roles' }));
    expect(await within(dialog).findAllByText(I.I13)).toHaveLength(2);
    expect(db.users.find((u) => u.email === 'admin@example.org')?.roles).toContain('ADMINISTRATOR');
  });

  it('shows the server refusal for the own account as I-13', async () => {
    server.use(
      http.put(`${usersUrl}/:id/roles`, () =>
        HttpResponse.json({ status: 409, code: 'OWN_ACCOUNT' }, { status: 409 }),
      ),
    );
    const { user, table } = await openUsers();
    const row = within(table)
      .getAllByRole('row')
      .find((r) => r.textContent.includes('dba@example.org'))!;
    await user.click(within(row).getByRole('button', { name: /^Change roles of/ }));
    const dialog = screen.getByRole('dialog', { name: /^Change roles of/ });
    await user.click(within(dialog).getByRole('button', { name: 'Save roles' }));
    expect(await within(dialog).findByText(I.I13)).toBeInTheDocument();
  });

  it('shows ERR-11 with "Try again" when the users cannot be loaded', async () => {
    server.use(
      http.get(usersUrl, () => HttpResponse.json({ status: 500, code: 'INTERNAL' }, { status: 500 })),
    );
    const user = userEvent.setup();
    renderApp('/admin/users', { as: 'admin@example.org' });
    expect(await screen.findByText(ERR.ERR11('users'))).toBeInTheDocument();
    server.resetHandlers();
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    expect(await screen.findByRole('table', { name: 'Users' })).toBeInTheDocument();
  });
});

describe('Add user (SCR-13, V-01, V-02, V-13 to V-15, ERR-16)', () => {
  it('shows every field rule on submit of the empty form', async () => {
    const { user, dialog } = await openAdd();
    await user.click(within(dialog).getByRole('button', { name: 'Add user' }));
    expect(await within(dialog).findByText(V.V01_USER)).toBeInTheDocument();
    expect(within(dialog).getByText(V.V13)).toBeInTheDocument();
    expect(within(dialog).getByText(V.V14)).toBeInTheDocument();
    expect(within(dialog).getByText(V.V15)).toBeInTheDocument();
    expect(within(dialog).getByRole('group', { name: 'Roles' })).toHaveAttribute(
      'aria-describedby',
      'roles-error',
    );
  });

  it('adds a user with two roles and shows them in the list', async () => {
    const { user, dialog } = await openAdd();
    await user.type(within(dialog).getByLabelText('E-mail address'), 'new.dev@example.org');
    await user.type(within(dialog).getByLabelText('Full name'), 'Nina Ivanova');
    await user.click(within(dialog).getByRole('checkbox', { name: 'Developer' }));
    await user.click(within(dialog).getByRole('checkbox', { name: 'DBA' }));
    await user.type(within(dialog).getByLabelText('Temporary password'), 'temporary-pass-1');
    await user.click(within(dialog).getByRole('button', { name: 'Add user' }));
    expect(await screen.findByText('User added.')).toBeInTheDocument();
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    const row = (await screen.findByText('new.dev@example.org')).closest('tr')!;
    expect(row).toHaveTextContent('Nina Ivanova');
    expect(row).toHaveTextContent('Developer, DBA');
  });

  it('shows ERR-16 under the e-mail when the address is taken', async () => {
    const { user, dialog } = await openAdd();
    const email = within(dialog).getByLabelText('E-mail address');
    await user.type(email, 'DEVELOPER@example.org');
    await user.type(within(dialog).getByLabelText('Full name'), 'Dmitri K');
    await user.click(within(dialog).getByRole('checkbox', { name: 'Developer' }));
    await user.type(within(dialog).getByLabelText('Temporary password'), 'temporary-pass-1');
    await user.click(within(dialog).getByRole('button', { name: 'Add user' }));
    expect(await within(dialog).findByText(ERR.ERR16)).toBeInTheDocument();
    expect(email).toHaveFocus();
  });

  it('shows ERR-19 in a toast for an unexpected server error and keeps the input', async () => {
    server.use(
      http.post(usersUrl, () => HttpResponse.json({ status: 500, code: 'INTERNAL' }, { status: 500 })),
    );
    const { user, dialog } = await openAdd();
    await user.type(within(dialog).getByLabelText('E-mail address'), 'new.dev@example.org');
    await user.type(within(dialog).getByLabelText('Full name'), 'Nina Ivanova');
    await user.click(within(dialog).getByRole('checkbox', { name: 'Tech lead' }));
    await user.type(within(dialog).getByLabelText('Temporary password'), 'temporary-pass-1');
    await user.click(within(dialog).getByRole('button', { name: 'Add user' }));
    expect(await screen.findByText(ERR.ERR19('not available'))).toBeInTheDocument();
    expect(within(dialog).getByLabelText('E-mail address')).toHaveValue('new.dev@example.org');
  });

  it('clears the form when it is cancelled', async () => {
    const { user, dialog } = await openAdd();
    await user.type(within(dialog).getByLabelText('Full name'), 'Nina');
    await user.click(within(dialog).getByRole('button', { name: 'Cancel' }));
    await user.click(screen.getByRole('button', { name: 'Add user' }));
    expect(within(screen.getByRole('dialog', { name: 'Add user' })).getByLabelText('Full name')).toHaveValue(
      '',
    );
  });
});
