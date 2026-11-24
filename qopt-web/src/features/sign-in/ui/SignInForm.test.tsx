import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { describe, expect, it, vi } from 'vitest';
import { server } from '@/mocks/server';
import { useSessionStore } from '@/entities/session';
import { ERR, V } from '@/shared/config/messages';
import { renderWithProviders } from '@/test/render';
import { SignInForm } from './SignInForm';

const sessionUrl = '*/api/v1/session';

function setup() {
  const onSignedIn = vi.fn();
  const user = userEvent.setup();
  renderWithProviders(<SignInForm onSignedIn={onSignedIn} />);
  return {
    user,
    onSignedIn,
    email: screen.getByLabelText('E-mail address'),
    password: screen.getByLabelText('Password'),
    submit: screen.getByRole('button', { name: 'Sign in' }),
  };
}

describe('SignInForm (SCR-01, V-01 to V-03, ERR-01, ERR-02)', () => {
  it('shows V-01 and V-03 on submit with empty fields and sends nothing', async () => {
    const sent = vi.fn();
    server.use(http.post(sessionUrl, sent));
    const { user, submit, email, password } = setup();
    await user.click(submit);
    expect(await screen.findByText(V.V01)).toBeInTheDocument();
    expect(screen.getByText(V.V03)).toBeInTheDocument();
    expect(email).toHaveAttribute('aria-invalid', 'true');
    expect(password).toHaveAttribute('aria-invalid', 'true');
    expect(sent).not.toHaveBeenCalled();
  });

  it('shows V-02 when the e-mail has no domain, on leaving the field', async () => {
    const { user, email } = setup();
    await user.type(email, 'developer@example');
    await user.tab();
    expect(await screen.findByText(V.V02)).toBeInTheDocument();
  });

  it('accepts surrounding spaces in the e-mail and signs in', async () => {
    const { user, email, password, submit, onSignedIn } = setup();
    await user.type(email, '  developer@example.org ');
    await user.type(password, 'demo');
    await user.click(submit);
    await vi.waitFor(() => expect(onSignedIn).toHaveBeenCalledOnce());
    expect(useSessionStore.getState().user?.email).toBe('developer@example.org');
    expect(useSessionStore.getState().status).toBe('signed-in');
  });

  it('shows ERR-01 in a focused banner for a wrong password and keeps the e-mail', async () => {
    const { user, email, password, submit } = setup();
    await user.type(email, 'tech.lead@example.org');
    await user.type(password, 'wrong');
    await user.click(submit);
    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent(ERR.ERR01);
    expect(alert).toHaveFocus();
    expect(email).toHaveValue('tech.lead@example.org');
    expect(useSessionStore.getState().status).not.toBe('signed-in');
  });

  it('shows ERR-02 for a deactivated account', async () => {
    const { user, email, password, submit } = setup();
    await user.type(email, 'former@example.org');
    await user.type(password, 'demo');
    await user.click(submit);
    expect(await screen.findByRole('alert')).toHaveTextContent(ERR.ERR02);
  });

  it('shows ERR-13 when the platform cannot be reached', async () => {
    server.use(http.post(sessionUrl, () => HttpResponse.error()));
    const { user, email, password, submit } = setup();
    await user.type(email, 'developer@example.org');
    await user.type(password, 'demo');
    await user.click(submit);
    expect(await screen.findByRole('alert')).toHaveTextContent(ERR.ERR13);
  });

  it('shows ERR-19 without a reference for an unexpected server error', async () => {
    server.use(
      http.post(sessionUrl, () => HttpResponse.json({ status: 500, code: 'INTERNAL' }, { status: 500 })),
    );
    const { user, email, password, submit } = setup();
    await user.type(email, 'developer@example.org');
    await user.type(password, 'demo');
    await user.click(submit);
    expect(await screen.findByRole('alert')).toHaveTextContent(ERR.ERR19('not available'));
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
