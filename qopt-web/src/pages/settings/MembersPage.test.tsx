import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import { db } from '@/mocks/db';
import { server } from '@/mocks/server';
import { ERR, S, V } from '@/shared/config/messages';
import { renderApp } from '@/test/render';

const url = '/projects/1/settings/members';

async function openAdd() {
  const user = userEvent.setup();
  renderApp(url, { as: 'admin@example.org' });
  await user.click(await screen.findByRole('button', { name: 'Add member' }));
  const dialog = screen.getByRole('dialog', { name: 'Add member' });
  const submit = async (email: string) => {
    if (email) await user.type(within(dialog).getByLabelText('E-mail'), email);
    await user.click(within(dialog).getByRole('button', { name: 'Add member' }));
  };
  return { dialog, submit };
}

describe('MembersPage (SCR-17, ADR 0073)', () => {
  it('shows a member the list, the owner first, without actions', async () => {
    renderApp(url, { as: 'developer@example.org' });
    const table = await screen.findByRole('table', { name: 'Members' });
    const rows = within(table).getAllByRole('row').slice(1);
    expect(rows).toHaveLength(4);
    expect(rows[0]).toHaveTextContent('Owner');
    expect(within(table).getByText('developer@example.org')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Add member' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /^Remove/ })).not.toBeInTheDocument();
  });

  it('adds a person by e-mail', async () => {
    db.projects[0]!.members = [];
    const { submit } = await openAdd();
    await submit('developer@example.org');
    expect(await screen.findByText(S.S06)).toBeInTheDocument();
    expect(await screen.findByRole('cell', { name: 'D. K.' })).toBeInTheDocument();
    expect(db.projects[0]!.members.map((m) => m.userId)).toEqual([1]);
  });

  it.each([
    ['', V.V01_USER],
    ['someone', V.V02],
    ['nobody@example.org', V.V17],
    ['former@example.org', V.V17],
  ])('refuses "%s"', async (email, text) => {
    const { dialog, submit } = await openAdd();
    await submit(email);
    expect(await within(dialog).findByText(text)).toBeInTheDocument();
  });

  it('removes a member after C-06; the owner has no such action', async () => {
    const user = userEvent.setup();
    renderApp(url, { as: 'admin@example.org' });
    await user.click(await screen.findByRole('button', { name: 'Remove D. K.' }));
    expect(screen.getAllByRole('button', { name: /^Remove / })).toHaveLength(3);
    const confirm = screen.getByRole('dialog', { name: 'Remove this member?' });
    await user.click(within(confirm).getByRole('button', { name: 'Remove' }));
    expect(await screen.findByText(S.S07)).toBeInTheDocument();
    await waitFor(() => expect(screen.queryByRole('cell', { name: 'D. K.' })).not.toBeInTheDocument());
  });

  it('shows ERR-11 when the members cannot be loaded', async () => {
    server.use(
      http.get('*/api/v1/projects/:projectId/members', () =>
        HttpResponse.json({ status: 500, code: 'INTERNAL' }, { status: 500 }),
      ),
    );
    renderApp(url, { as: 'developer@example.org' });
    expect(await screen.findByText(ERR.ERR11('members'))).toBeInTheDocument();
  });
});
