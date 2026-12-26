import { act, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { server } from '@/mocks/server';
import { useSessionStore } from '@/entities/session';
import { serverIdentity, setIdentityGateway, SIGN_IN_URL } from '@/shared/api';
import { ERR, I } from '@/shared/config/messages';
import { demoIdentity } from '@/mocks/identity';
import { renderApp } from '@/test/render';

describe('App routing and guards (UX spec 3.3, 3.4)', () => {
  it('sends a guest to sign in and returns to the page asked for after sign-in', async () => {
    const user = userEvent.setup();
    renderApp('/projects/1/verifications');
    expect(await screen.findByRole('heading', { level: 1, name: 'Query Optimizer' })).toBeInTheDocument();
    expect(window.location.pathname).toBe('/sign-in');
    expect(new URLSearchParams(window.location.search).get('next')).toBe('/projects/1/verifications');

    // The demo stand-in for the Keycloak login page (ADR 0019).
    await user.click(screen.getByRole('link', { name: 'Sign in' }));
    expect(await screen.findByRole('heading', { level: 1, name: 'Demo sign-in' })).toBeInTheDocument();
    await user.type(screen.getByLabelText('E-mail address'), 'developer@example.org');
    await user.type(screen.getByLabelText('Password'), 'demo');
    await user.click(screen.getByRole('button', { name: 'Sign in' }));

    expect(await screen.findByRole('heading', { level: 1, name: 'Verifications' })).toBeInTheDocument();
    expect(window.location.pathname).toBe('/projects/1/verifications');
    expect(sessionStorage.getItem('qopt.signIn.next')).toBeNull();
  });

  it('keeps ERR-01 on the demo sign-in page for a wrong password', async () => {
    const user = userEvent.setup();
    renderApp('/demo-sign-in');
    expect(await screen.findByRole('heading', { level: 1, name: 'Demo sign-in' })).toBeInTheDocument();
    await user.type(screen.getByLabelText('E-mail address'), 'tech.lead@example.org');
    await user.type(screen.getByLabelText('Password'), 'not-the-password');
    await user.click(screen.getByRole('button', { name: 'Sign in' }));
    expect(await screen.findByRole('alert')).toHaveTextContent(ERR.ERR01);
    expect(window.location.pathname).toBe('/demo-sign-in');
    expect(useSessionStore.getState().status).toBe('guest');
  });

  it('returns a deactivated account to the sign-in page with ERR-02, as the platform refuses it', async () => {
    const user = userEvent.setup();
    renderApp('/demo-sign-in?next=%2Fprojects%2F1%2Fsuggestions');
    expect(await screen.findByRole('heading', { level: 1, name: 'Demo sign-in' })).toBeInTheDocument();
    await user.type(screen.getByLabelText('E-mail address'), 'former@example.org');
    await user.type(screen.getByLabelText('Password'), 'demo');
    await user.click(screen.getByRole('button', { name: 'Sign in' }));
    expect(await screen.findByRole('heading', { level: 1, name: 'Query Optimizer' })).toBeInTheDocument();
    const alert = screen.getByRole('alert');
    expect(alert).toHaveTextContent(ERR.ERR02);
    // the focus moves in an effect after the page is shown, so a busy machine can be a moment late
    await waitFor(() => expect(alert).toHaveFocus());
    const params = new URLSearchParams(window.location.search);
    expect(params.get('error')).toBe('ACCOUNT_DEACTIVATED');
    expect(params.get('next')).toBe('/projects/1/suggestions');
  });

  it('shows ERR-19 for any other refusal code on the sign-in page', async () => {
    renderApp('/sign-in?error=SOMETHING_ELSE');
    expect(await screen.findByRole('alert')).toHaveTextContent(ERR.ERR19('not available'));
  });

  describe('with the server gateway (Keycloak through the API service, ADR 0019)', () => {
    afterEach(() => setIdentityGateway(demoIdentity));

    it('leads to the Keycloak authorization address and keeps the page asked for', async () => {
      setIdentityGateway(serverIdentity);
      renderApp('/projects/1/verifications');
      const link = await screen.findByRole('link', { name: 'Sign in' });
      expect(link).toHaveAttribute('href', SIGN_IN_URL);
      // A full page load: React Router leaves it to the browser (reloadDocument), jsdom does not navigate.
      link.addEventListener('click', (e) => e.preventDefault());
      await userEvent.setup().click(link);
      expect(sessionStorage.getItem('qopt.signIn.next')).toBe('/projects/1/verifications');
    });

    it('opens the saved page when the browser comes back signed in', async () => {
      setIdentityGateway(serverIdentity);
      sessionStorage.setItem('qopt.signIn.next', '/projects/2/verifications');
      renderApp('/', { as: 'developer@example.org' });
      expect(await screen.findByRole('heading', { level: 1, name: 'Verifications' })).toBeInTheDocument();
      expect(window.location.pathname).toBe('/projects/2/verifications');
      expect(sessionStorage.getItem('qopt.signIn.next')).toBeNull();
    });

    it('ignores an unsafe saved page', async () => {
      sessionStorage.setItem('qopt.signIn.next', '//evil.example/');
      renderApp('/', { as: 'developer@example.org' });
      expect(await screen.findByRole('heading', { level: 1, name: 'Problems' })).toBeInTheDocument();
      expect(window.location.pathname).toBe('/projects/1/problems');
    });

    it('signs out with a form POST to /logout carrying the CSRF token, then shows I-01 after the reload', async () => {
      setIdentityGateway(serverIdentity);
      document.cookie = 'XSRF-TOKEN=csrf-42; path=/';
      const submitted: { action: string; method: string; csrf: string | null }[] = [];
      const submit = vi.spyOn(HTMLFormElement.prototype, 'submit').mockImplementation(function (
        this: HTMLFormElement,
      ) {
        submitted.push({
          action: new URL(this.action).pathname,
          method: this.method,
          csrf: new FormData(this).get('_csrf') as string | null,
        });
      });
      const user = userEvent.setup();
      const first = renderApp('/projects/1/problems', { as: 'developer@example.org' });
      await user.click(await screen.findByRole('button', { name: /Account menu/ }));
      await user.click(screen.getByRole('button', { name: 'Sign out' }));
      expect(submitted).toEqual([{ action: '/logout', method: 'post', csrf: 'csrf-42' }]);
      submit.mockRestore();
      document.cookie = 'XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT; path=/';

      // The server ends the session and returns the browser to the application: a fresh start as a guest.
      first.unmount();
      sessionStorage.removeItem('qopt.mock.session');
      useSessionStore.setState({ status: 'unknown', user: null, notice: null });
      renderApp('/projects/1/problems');
      expect(await screen.findByText(I.I01)).toBeInTheDocument();
      expect(sessionStorage.getItem('qopt.signedOut')).toBeNull();
    });
  });

  it('sends a signed-in user who opens the sign-in page to the last project', async () => {
    localStorage.setItem('qopt.lastProject', '2');
    renderApp('/sign-in', { as: 'developer@example.org' });
    expect(await screen.findByRole('heading', { level: 1, name: 'Problems' })).toBeInTheDocument();
    expect(window.location.pathname).toBe('/projects/2/problems');
  });

  it('ignores an unsafe "next" address after sign-in', async () => {
    renderApp('/sign-in?next=https%3A%2F%2Fevil.example%2F', { as: 'developer@example.org' });
    expect(await screen.findByRole('heading', { level: 1, name: 'Problems' })).toBeInTheDocument();
    expect(window.location.pathname).toBe('/projects/1/problems');
  });

  it('opens the problems of the default project at the root address', async () => {
    renderApp('/', { as: 'developer@example.org' });
    expect(await screen.findByRole('heading', { level: 1, name: 'Problems' })).toBeInTheDocument();
    expect(window.location.pathname).toBe('/projects/1/problems');
  });

  it('opens the project list after sign-in when the user has no project yet (empty platform)', async () => {
    server.use(
      http.get('*/api/v1/session', () =>
        HttpResponse.json({
          id: 1,
          displayName: 'A. D.',
          email: 'admin@example.org',
          roles: ['ADMINISTRATOR'],
          lastProjectId: null,
        }),
      ),
      http.get('*/api/v1/projects', () => HttpResponse.json([])),
    );
    renderApp('/', { as: 'admin@example.org' });
    expect(await screen.findByRole('heading', { level: 1, name: 'Projects' })).toBeInTheDocument();
    expect(window.location.pathname).toBe('/projects');
    expect(localStorage.getItem('qopt.lastProject')).toBeNull();
  });

  it('forgets a remembered project that no longer exists', async () => {
    localStorage.setItem('qopt.lastProject', '999');
    renderApp('/projects/999/problems', { as: 'developer@example.org' });
    await waitFor(() => expect(localStorage.getItem('qopt.lastProject')).toBeNull());
  });

  it('shows "Page not found" for an unknown address inside the shell', async () => {
    renderApp('/no-such-page', { as: 'developer@example.org' });
    expect(await screen.findByRole('heading', { level: 1, name: 'Page not found' })).toBeInTheDocument();
    expect(screen.getByText(ERR.ERR18)).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Back to Problems' })).toHaveAttribute(
      'href',
      '/projects/1/problems',
    );
  });

  it('shows "Access denied" to a developer on Administration and hides the menu item', async () => {
    renderApp('/admin/users', { as: 'developer@example.org' });
    expect(await screen.findByRole('heading', { level: 1, name: 'Access denied' })).toBeInTheDocument();
    expect(screen.getByText(ERR.ERR17)).toBeInTheDocument();
    const nav = screen.getByRole('navigation', { name: 'Sections' });
    expect(within(nav).queryByRole('link', { name: 'Administration' })).not.toBeInTheDocument();
  });

  it('shows Administration to an administrator and redirects /admin to the users tab', async () => {
    renderApp('/admin', { as: 'admin@example.org' });
    expect(await screen.findByRole('heading', { level: 1, name: 'Administration' })).toBeInTheDocument();
    expect(window.location.pathname).toBe('/admin/users');
    const nav = screen.getByRole('navigation', { name: 'Sections' });
    expect(within(nav).getByRole('link', { name: 'Administration' })).toBeInTheDocument();
  });

  it('redirects project settings to the connection tab and a project to its problems', async () => {
    renderApp('/projects/1/settings', { as: 'developer@example.org' });
    expect(await screen.findByRole('heading', { level: 1, name: 'Project settings' })).toBeInTheDocument();
    expect(window.location.pathname).toBe('/projects/1/settings/connection');
  });
});

describe('App: global handling of failed API calls (UX spec section 7)', () => {
  it('ends the session on 401 and shows I-02 on the sign-in page', async () => {
    renderApp('/projects/1/suggestions', { as: 'developer@example.org' });
    expect(await screen.findByRole('heading', { level: 1, name: 'Suggestions' })).toBeInTheDocument();
    // The menu's counts have already loaded the problems (ADR 0061), so the first call only the Problems page makes,
    // its endpoint list, returns 401.
    server.use(
      http.get('*/api/v1/projects/:projectId/endpoints', () =>
        HttpResponse.json({ status: 401, code: 'UNAUTHENTICATED' }, { status: 401 }),
      ),
    );
    const user = userEvent.setup();
    const nav = screen.getByRole('navigation', { name: 'Sections' });
    await user.click(within(nav).getByRole('link', { name: 'Problems' }));
    expect(await screen.findByText(I.I02)).toBeInTheDocument();
    expect(useSessionStore.getState().notice).toBe('expired');
    expect(new URLSearchParams(window.location.search).get('next')).toBe('/projects/1/problems');
  });

  it('shows "Access denied" in place when a page load returns 403', async () => {
    server.use(
      http.get('*/api/v1/users', () =>
        HttpResponse.json({ status: 403, code: 'FORBIDDEN' }, { status: 403 }),
      ),
    );
    renderApp('/admin/users', { as: 'admin@example.org' });
    expect(await screen.findByRole('heading', { level: 1, name: 'Access denied' })).toBeInTheDocument();
    // The address is kept, so Back and Reload behave as expected.
    expect(window.location.pathname).toBe('/admin/users');
  });

  it('shows "Page not found" in place when the problem of the address does not exist', async () => {
    renderApp('/projects/1/problems/999?view=full', { as: 'developer@example.org' });
    expect(await screen.findByText(ERR.ERR18)).toBeInTheDocument();
  });

  it('shows the connection banner (ERR-13) on a network failure and clears it after a successful call', async () => {
    // Every call of the page fails; the banner is cleared by the next successful call, so none may succeed.
    server.use(
      http.get('*/api/v1/projects*', () => HttpResponse.error()),
      http.get('*/api/v1/problem-types', () => HttpResponse.error()),
    );
    renderApp('/projects/1/problems', { as: 'developer@example.org' });
    expect(await screen.findByText(ERR.ERR13)).toBeInTheDocument();
    expect(await screen.findByText(ERR.ERR11('problems'))).toBeInTheDocument();

    server.resetHandlers();
    const user = userEvent.setup();
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    expect(await screen.findByRole('link', { name: 'Same query repeated: visits' })).toBeInTheDocument();
    await waitFor(() => expect(screen.queryByText(ERR.ERR13)).not.toBeInTheDocument());
  });

  it('shows ERR-19 with the reference in a toast when an action fails on the server', async () => {
    server.use(
      http.patch('*/api/v1/verifications/:id', () =>
        HttpResponse.json({ status: 500, code: 'INTERNAL', reference: 'AB12-CD34' }, { status: 500 }),
      ),
    );
    const user = userEvent.setup();
    renderApp('/projects/1/suggestions/206/verify', { as: 'developer@example.org' });
    await user.click(await screen.findByRole('button', { name: 'Start verification' }));
    await user.click(await screen.findByRole('button', { name: 'Cancel verification' }));
    const dialog = screen.getByRole('dialog', { name: 'Cancel this verification?' });
    await user.click(within(dialog).getByRole('button', { name: 'Cancel verification' }));
    expect(await screen.findByText(ERR.ERR19('AB12-CD34'))).toBeInTheDocument();
  });
});

describe('App shell', () => {
  it('signs out from the account menu and shows I-01', async () => {
    const user = userEvent.setup();
    renderApp('/projects/1/problems', { as: 'tech.lead@example.org' });
    const trigger = await screen.findByRole('button', { name: /Account menu/ });
    expect(trigger).toHaveTextContent('Tech lead, Developer');
    await user.click(trigger);
    await user.click(screen.getByRole('button', { name: 'Sign out' }));
    expect(await screen.findByText(I.I01)).toBeInTheDocument();
    expect(sessionStorage.getItem('qopt.mock.session')).toBeNull();
  });

  it('closes the account menu with Escape and returns the focus to its button', async () => {
    const user = userEvent.setup();
    renderApp('/projects/1/problems', { as: 'developer@example.org' });
    const trigger = await screen.findByRole('button', { name: /Account menu/ });
    await user.click(trigger);
    expect(trigger).toHaveAttribute('aria-expanded', 'true');
    await user.keyboard('{Escape}');
    expect(trigger).toHaveAttribute('aria-expanded', 'false');
    expect(trigger).toHaveFocus();
  });

  it('switches the theme from the account menu and remembers the choice', async () => {
    const user = userEvent.setup();
    renderApp('/projects/1/problems', { as: 'developer@example.org' });
    await user.click(await screen.findByRole('button', { name: /Account menu/ }));
    await user.click(screen.getByRole('radio', { name: 'Dark' }));
    expect(document.documentElement).toHaveAttribute('data-theme', 'dark');
    expect(localStorage.getItem('qopt.display')).toContain('"theme":"dark"');
    await user.click(screen.getByRole('radio', { name: 'System' }));
    expect(document.documentElement).not.toHaveAttribute('data-theme');
  });

  it('switches the project and keeps the section', async () => {
    const user = userEvent.setup();
    renderApp('/projects/1/verifications', { as: 'developer@example.org' });
    expect(await screen.findByRole('heading', { level: 1, name: 'Verifications' })).toBeInTheDocument();
    const switcher = screen.getByRole('button', { name: /Project/ });
    await waitFor(() => expect(switcher).toHaveTextContent('Spring PetClinic'));
    await user.click(switcher);
    await user.click(screen.getByRole('link', { name: 'Visits Service' }));
    await waitFor(() => expect(window.location.pathname).toBe('/projects/2/verifications'));
    expect(localStorage.getItem('qopt.lastProject')).toBe('2');
  });

  describe('navigation per device class (ADR 0014)', () => {
    const resize = (width: number, height: number) => {
      Object.defineProperty(window, 'innerWidth', { configurable: true, value: width });
      Object.defineProperty(window, 'innerHeight', { configurable: true, value: height });
      window.dispatchEvent(new Event('resize'));
    };
    afterEach(() => resize(1024, 768));

    it('shows a bottom tab bar on a phone, without Administration for a developer', async () => {
      resize(390, 844);
      renderApp('/projects/1/problems', { as: 'developer@example.org' });
      const tabs = await screen.findByRole('navigation', { name: 'Sections' });
      expect(
        within(tabs)
          .getAllByRole('link')
          .map((a) => a.getAttribute('aria-label')),
      ).toEqual(['Problems', 'Fix plan', 'Suggestions', 'Verifications', 'Versions', 'Project settings']);
      expect(within(tabs).getByRole('link', { name: 'Problems' })).toHaveAttribute('aria-current', 'page');
      expect(screen.queryByRole('complementary', { name: 'Main menu' })).not.toBeInTheDocument();
    });

    it('gives the Administrator one more tab, Administration', async () => {
      resize(390, 844);
      renderApp('/projects/1/problems', { as: 'admin@example.org' });
      const tabs = await screen.findByRole('navigation', { name: 'Sections' });
      expect(within(tabs).getAllByRole('link')).toHaveLength(6);
      expect(within(tabs).getByRole('link', { name: 'Admin, Administration' })).toHaveTextContent('Admin');
    });

    it('shows a side rail on a tablet that expands to labels and remembers it', async () => {
      const user = userEvent.setup();
      resize(834, 1194);
      renderApp('/projects/1/problems', { as: 'developer@example.org' });
      const expand = await screen.findByRole('button', { name: 'Expand menu' });
      expect(expand).toHaveAttribute('aria-expanded', 'false');
      await user.click(expand);
      expect(screen.getByRole('button', { name: 'Collapse menu' })).toHaveAttribute('aria-expanded', 'true');
      expect(localStorage.getItem('qopt.rail')).toBe('expanded');
    });

    it('rebuilds the navigation when the window changes class', async () => {
      renderApp('/projects/1/problems', { as: 'developer@example.org' });
      expect(await screen.findByRole('complementary', { name: 'Main menu' })).toBeInTheDocument();
      act(() => resize(390, 844));
      expect(screen.queryByRole('complementary', { name: 'Main menu' })).not.toBeInTheDocument();
      expect(screen.getByRole('banner', { name: 'Main menu' })).toBeInTheDocument();
    });

    it('shows the read-only status note on a watch', async () => {
      resize(198, 242);
      renderApp('/projects/1/problems', { as: 'developer@example.org' });
      expect(await screen.findByText('Status only. Open on a larger screen to act.')).toBeInTheDocument();
    });
  });
});
