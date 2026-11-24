import { render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router';
import { describe, expect, it } from 'vitest';
import { useSessionStore } from '@/entities/session';
import type { Role } from '@/shared/api/types';
import { RequireAccess } from './guards';

function SignInProbe() {
  const location = useLocation();
  return <p>Sign-in page {location.search}</p>;
}

function renderAt(route: string, roles?: Role[]) {
  if (roles)
    useSessionStore.getState().setUser({ id: 1, displayName: 'D. K.', email: 'd@example.org', roles });
  else useSessionStore.getState().setGuest();
  render(
    <MemoryRouter initialEntries={[route]}>
      <Routes>
        <Route path="/sign-in" element={<SignInProbe />} />
        <Route
          path="/admin/users"
          element={
            <RequireAccess rule={{ roles: ['ADMINISTRATOR'] }}>
              <p>Users page</p>
            </RequireAccess>
          }
        />
        <Route
          path="/projects/1/problems"
          element={
            <RequireAccess>
              <p>Problems page</p>
            </RequireAccess>
          }
        />
      </Routes>
    </MemoryRouter>,
  );
}

describe('RequireAccess (UX spec 3.3, 3.4)', () => {
  it('sends a guest to sign in and keeps the address to return to', async () => {
    renderAt('/projects/1/problems?type=FULL_SCAN');
    expect(
      await screen.findByText(
        `Sign-in page ?next=${encodeURIComponent('/projects/1/problems?type=FULL_SCAN')}`,
      ),
    ).toBeInTheDocument();
  });

  it('opens a page without a role rule for any signed-in user', () => {
    renderAt('/projects/1/problems', ['DBA']);
    expect(screen.getByText('Problems page')).toBeInTheDocument();
  });

  it('shows "Access denied" (ERR-17) on Administration for a tech lead', () => {
    renderAt('/admin/users', ['TECH_LEAD', 'DEVELOPER']);
    expect(screen.getByRole('heading', { name: 'Access denied' })).toBeInTheDocument();
    expect(
      screen.getByText(
        'You do not have permission to open this page. Ask an administrator if you need access.',
      ),
    ).toBeInTheDocument();
    expect(screen.queryByText('Users page')).not.toBeInTheDocument();
  });

  it('opens Administration for an administrator', () => {
    renderAt('/admin/users', ['ADMINISTRATOR']);
    expect(screen.getByText('Users page')).toBeInTheDocument();
  });
});
