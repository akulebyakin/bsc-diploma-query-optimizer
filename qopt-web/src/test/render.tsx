import { QueryClient } from '@tanstack/react-query';
import { render } from '@testing-library/react';
import type { ReactElement } from 'react';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { App } from '@/app/App';
import { AppProviders } from '@/app/providers/AppProviders';
import { createQueryClient } from '@/app/providers/query-client';
import { useSessionStore } from '@/entities/session';
import type { CurrentUser } from '@/shared/api/types';
import { db } from '@/mocks/db';

/** Signs a demo user in for the mock server and the session store, without the sign-in page. */
export function signInAs(email: string): CurrentUser {
  const u = db.users.find((x) => x.email === email);
  if (!u) throw new Error(`No demo user ${email}`);
  sessionStorage.setItem('qopt.mock.session', String(u.id));
  const user: CurrentUser = {
    id: u.id,
    displayName: u.displayName,
    email: u.email,
    roles: u.roles,
    lastProjectId: 1,
  };
  useSessionStore.getState().setUser(user);
  return user;
}

export function renderWithProviders(
  ui: ReactElement,
  { path = '/', route = '/' }: { path?: string; route?: string } = {},
) {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
  });
  const router = createMemoryRouter(
    [
      { path, element: ui },
      { path: '*', element: <p>Other page</p> },
    ],
    { initialEntries: [route] },
  );
  return {
    client,
    router,
    ...render(
      <AppProviders client={client}>
        <RouterProvider router={router} />
      </AppProviders>,
    ),
  };
}

/**
 * Renders the whole application (App: session check, router with every route and guard, shell) at `route`, with
 * the production query client and its global error handling. Retries are off so error states appear at once.
 * Pass `as` to sign a demo user in on the mock server first; the session check then finds them.
 */
export function renderApp(route: string, { as }: { as?: string } = {}) {
  if (as) {
    const u = db.users.find((x) => x.email === as);
    if (!u) throw new Error(`No demo user ${as}`);
    sessionStorage.setItem('qopt.mock.session', String(u.id));
  }
  window.history.pushState({}, '', route);
  const client = createQueryClient();
  const defaults = client.getDefaultOptions();
  client.setDefaultOptions({ ...defaults, queries: { ...defaults.queries, retry: false } });
  return {
    client,
    ...render(
      <AppProviders client={client}>
        <App />
      </AppProviders>,
    ),
  };
}
