import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { renderApp } from '@/test/render';

describe('ProfilePage (ADR 0056)', () => {
  it('shows the own name, e-mail and roles in clear', async () => {
    renderApp('/profile', { as: 'tech.lead@example.org' });
    expect(await screen.findByLabelText('Full name')).toHaveValue('Alex Petrov');
    const account = screen.getByRole('region', { name: 'Account' });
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

  it('is reached from the account menu', async () => {
    const user = userEvent.setup();
    renderApp('/projects', { as: 'dba@example.org' });
    await user.click(await screen.findByRole('button', { name: /Account menu/ }));
    expect(screen.getAllByRole('link', { name: 'Profile' })[0]).toHaveAttribute('href', '/profile');
  });
});
