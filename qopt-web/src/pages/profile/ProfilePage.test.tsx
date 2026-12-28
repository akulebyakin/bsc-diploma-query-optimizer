import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { renderApp } from '@/test/render';

describe('ProfilePage (ADR 0056)', () => {
  it('shows the own name, e-mail and roles in clear', async () => {
    renderApp('/profile', { as: 'tech.lead@example.org' });
    expect(await screen.findByLabelText('Full name')).toHaveValue('Alex Petrov');
    const account = screen.getByRole('region', { name: 'Sign-in' });
    expect(within(account).getByText('tech.lead@example.org')).toBeInTheDocument();
    expect(within(account).getByText(/Tech lead/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Save name' })).toBeDisabled();
  });

  it('saves a new name and the account menu shows the new initials', async () => {
    const user = userEvent.setup();
    renderApp('/profile', { as: 'developer@example.org' });
    const field = await screen.findByLabelText('Full name');
    await user.clear(field);
    await user.type(field, '  Dana   van Kowalski ');
    await user.click(screen.getByRole('button', { name: 'Save name' }));
    expect(await screen.findByText('Name saved.')).toBeInTheDocument();
    expect(field).toHaveValue('Dana van Kowalski');
    expect(await screen.findAllByText('D. v. K.')).not.toHaveLength(0);
  });

  it('refuses a blank name without asking the server', async () => {
    const user = userEvent.setup();
    renderApp('/profile', { as: 'dba@example.org' });
    const field = await screen.findByLabelText('Full name');
    await user.clear(field);
    await user.type(field, '   ');
    await user.click(screen.getByRole('button', { name: 'Save name' }));
    expect(await screen.findByText('Enter your full name.')).toBeInTheDocument();
  });

  it('holds the display settings; their old address leads here', async () => {
    renderApp('/settings/display', { as: 'dba@example.org' });
    const display = await screen.findByRole('region', { name: 'Display' });
    expect(within(display).getByRole('slider', { name: 'Text size' })).toBeInTheDocument();
    expect(window.location.pathname).toBe('/profile');
  });

  it('is reached from the account menu', async () => {
    const user = userEvent.setup();
    renderApp('/projects', { as: 'dba@example.org' });
    await user.click(await screen.findByRole('button', { name: /Account menu/ }));
    expect(screen.getAllByRole('link', { name: 'Account' })[0]).toHaveAttribute('href', '/profile');
  });

  it('creates an agent key, shows it once with the Claude Code command, and revokes it (ADR 0063)', async () => {
    const user = userEvent.setup();
    renderApp('/profile', { as: 'developer@example.org' });
    const card = await screen.findByRole('region', { name: 'AI agents' });
    expect(await within(card).findByText('No keys.')).toBeInTheDocument();
    await user.click(within(card).getByRole('button', { name: 'New key' }));
    const dialog = await screen.findByRole('dialog', { name: 'New agent key' });
    await user.click(within(dialog).getByRole('button', { name: 'Create key' }));
    expect(within(dialog).getByText('Enter a name.')).toBeInTheDocument();
    await user.type(within(dialog).getByLabelText('Name'), 'Claude Code');
    await user.selectOptions(within(dialog).getByLabelText('Project'), 'Spring PetClinic');
    await user.click(within(dialog).getByRole('radio', { name: 'Read and verify' }));
    await user.click(within(dialog).getByRole('button', { name: 'Create key' }));
    const done = await screen.findByRole('dialog', { name: 'Agent key created' });
    const key = within(done).getByLabelText<HTMLInputElement>('Agent key').value;
    expect(key).toMatch(/^qak_[A-Za-z0-9_-]{43}$/);
    expect(
      within(done).getByText(new RegExp(`claude mcp add --transport http qopt .*/api/v1/mcp`)),
    ).toBeInTheDocument();
    await user.click(within(done).getByRole('button', { name: 'Done' }));
    expect(await within(card).findByText('Claude Code')).toBeInTheDocument();
    expect(within(card).getByText(new RegExp(`…${key.slice(-4)}`))).toBeInTheDocument();
    await user.click(within(card).getByRole('button', { name: 'Revoke Claude Code' }));
    await user.click(await screen.findByRole('button', { name: 'Revoke' }));
    expect(await within(card).findByText('Revoked')).toBeInTheDocument();
  });
});
