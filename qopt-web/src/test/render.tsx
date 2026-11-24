import { QueryClient } from '@tanstack/react-query';
import { render } from '@testing-library/react';
import type { ReactElement } from 'react';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { AppProviders } from '@/app/providers/AppProviders';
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
