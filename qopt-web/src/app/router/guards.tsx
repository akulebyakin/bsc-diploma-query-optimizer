import { lazy, Suspense, useEffect, type ReactNode } from 'react';
import { Navigate, Outlet, useLocation, useSearchParams } from 'react-router';
import { homePath } from '@/entities/project';
import { canOpen, useSessionStore, type RouteRule } from '@/entities/session';
import { AccessDeniedPage } from '@/pages/system';
import { forgetNextPage, rememberedNextPage } from '@/shared/api';
import { paths } from '@/shared/config/routes';
import { safeNextPath } from '@/shared/lib/safe-next';
import { SkeletonBlock } from '@/shared/ui';
import { AppShell, GuestShell } from '@/widgets/app-shell';

/**
 * Route guard (UX spec 3.3 and 3.4): guests go to sign-in and come back to the same address afterwards; a
 * signed-in user without the role sees "Access denied". The server checks every request again.
 */
export function RequireAccess({ rule = {}, children }: { rule?: RouteRule; children: ReactNode }) {
  const status = useSessionStore((s) => s.status);
  const user = useSessionStore((s) => s.user);
  const location = useLocation();
  if (status === 'unknown') return <SkeletonBlock label="Checking your session" />;
  const decision = canOpen(user, rule);
  if (decision === 'sign-in') {
    const next = `${location.pathname}${location.search}`;
    return <Navigate to={`${paths.signIn}?next=${encodeURIComponent(next)}`} replace />;
  }
  if (decision === 'deny') return <AccessDeniedPage />;
  return <>{children}</>;
}

/** Whether a page can be read without a sign-in: only the catalogue of problem types (ADR 0084). */
const openToGuests = (pathname: string) =>
  pathname === paths.problemTypes || pathname.startsWith(`${paths.problemTypes}/`);

/** Frame of every page: the application for a signed-in user, a plain header for a guest on an open page. */
export function AppFrame() {
  const status = useSessionStore((s) => s.status);
  const { pathname } = useLocation();
  if (status === 'guest' && openToGuests(pathname)) return <GuestShell />;
  return (
    <RequireAccess>
      <AppShell />
    </RequireAccess>
  );
}

/**
 * Where a signed-in user goes from SCR-01 or the root address: the page asked for (the `next` parameter, or the one
 * saved before the round trip to Keycloak), else the last project's Problems, or the project list when the user has
 * no project yet (empty platform). Only same-application paths count.
 */
export function SignedInRedirect() {
  const user = useSessionStore((s) => s.user);
  const [params] = useSearchParams();
  const target =
    safeNextPath(params.get('next')) ?? safeNextPath(rememberedNextPage()) ?? homePath(user?.lastProjectId);
  useEffect(() => forgetNextPage(), []);
  return <Navigate to={target} replace />;
}

/** Pages for guests only (SCR-01 and the demo sign-in): a signed-in user is sent on by SignedInRedirect. */
export function GuestOnly({ children }: { children: ReactNode }) {
  const status = useSessionStore((s) => s.status);
  if (status === 'unknown') return null;
  if (status === 'signed-in') return <SignedInRedirect />;
  return <>{children}</>;
}

const SignInPage = lazy(() => import('@/pages/sign-in').then((m) => ({ default: m.SignInPage })));

export function SignInRoute() {
  return (
    <Suspense fallback={null}>
      <SignInPage />
    </Suspense>
  );
}

export function AdminGuard() {
  return (
    <RequireAccess rule={{ roles: ['ADMINISTRATOR'] }}>
      <Outlet />
    </RequireAccess>
  );
}
