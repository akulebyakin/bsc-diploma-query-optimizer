import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { ERR, V } from '@/shared/config/messages';
import { renderWithProviders } from '@/test/render';
import { SignInForm } from './SignInForm';

function setup(result: string | null = null) {
  const onSubmit = vi.fn().mockResolvedValue(result);
  const user = userEvent.setup();
  renderWithProviders(<SignInForm onSubmit={onSubmit} />);
  return {
    user,
    onSubmit,
    email: screen.getByLabelText('E-mail address'),
    password: screen.getByLabelText('Password'),
    submit: screen.getByRole('button', { name: 'Sign in' }),
  };
}

describe('SignInForm (demo stand-in for the Keycloak page: V-01 to V-03, failure banner)', () => {
  it('shows V-01 and V-03 on submit with empty fields and sends nothing', async () => {
    const { user, submit, email, password, onSubmit } = setup();
    await user.click(submit);
    expect(await screen.findByText(V.V01)).toBeInTheDocument();
    expect(screen.getByText(V.V03)).toBeInTheDocument();
    expect(email).toHaveAttribute('aria-invalid', 'true');
    expect(password).toHaveAttribute('aria-invalid', 'true');
    expect(onSubmit).not.toHaveBeenCalled();
  });

  it('shows V-02 when the e-mail has no domain, on leaving the field', async () => {
    const { user, email } = setup();
    await user.type(email, 'developer@example');
    await user.tab();
    expect(await screen.findByText(V.V02)).toBeInTheDocument();
  });

  it('trims the e-mail and submits the values; no banner when the account is accepted', async () => {
    const { user, email, password, submit, onSubmit } = setup(null);
    await user.type(email, '  developer@example.org ');
    await user.type(password, 'demo');
    await user.click(submit);
    await vi.waitFor(() => expect(onSubmit).toHaveBeenCalledOnce());
    expect(onSubmit).toHaveBeenCalledWith({ email: 'developer@example.org', password: 'demo' });
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });

  it('shows the failure in a focused banner and keeps the e-mail', async () => {
    const { user, email, password, submit } = setup(ERR.ERR01);
    await user.type(email, 'tech.lead@example.org');
    await user.type(password, 'wrong');
    await user.click(submit);
    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent(ERR.ERR01);
    expect(alert).toHaveFocus();
    expect(email).toHaveValue('tech.lead@example.org');
  });

  it('shows and hides the password with the toggle', async () => {
    const { user, password } = setup();
    expect(password).toHaveAttribute('type', 'password');
    await user.click(screen.getByRole('button', { name: 'Show password' }));
    expect(password).toHaveAttribute('type', 'text');
    await user.click(screen.getByRole('button', { name: 'Hide password' }));
    expect(password).toHaveAttribute('type', 'password');
  });
});
