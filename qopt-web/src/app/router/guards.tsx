import { lazy, Suspense, type ReactNode } from 'react';
import { Navigate, Outlet, useLocation, useSearchParams } from 'react-router';
import { lastProject } from '@/entities/project';
import { canOpen, useSessionStore, type RouteRule } from '@/entities/session';
import { AccessDeniedPage } from '@/pages/system';
import { paths } from '@/shared/config/routes';
import { safeNextPath } from '@/shared/lib/safe-next';
import { SkeletonBlock } from '@/shared/ui';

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

/** After sign-in (or when a signed-in user opens SCR-01): the page asked for, else the last project's Problems. */
export function GuestOnly({ children }: { children: ReactNode }) {
  const status = useSessionStore((s) => s.status);
  const user = useSessionStore((s) => s.user);
  const [params] = useSearchParams();
  if (status === 'unknown') return null;
  if (status === 'signed-in') {
    const target =
      safeNextPath(params.get('next')) ?? paths.problems(lastProject() ?? user?.lastProjectId ?? 1);
    return <Navigate to={target} replace />;
  }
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
