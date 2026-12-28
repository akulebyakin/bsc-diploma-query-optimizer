import { Navigate, type RouteObject } from 'react-router';
import { NotFoundPage } from '@/pages/system';
import { env } from '@/shared/config/env';
import { paths } from '@/shared/config/routes';
import { AdminGuard, AppFrame, GuestOnly, RequireAccess, SignedInRedirect, SignInRoute } from './guards';
import { RouteError } from './RouteError';

/**
 * Stand-in for the Keycloak login page, only in builds on the mock API (demo, development, tests). Real builds
 * leave the application for /oauth2/authorization/keycloak instead (ADR 0019).
 */
export const demoSignInRoute: RouteObject = {
  path: paths.demoSignIn,
  errorElement: <RouteError />,
  lazy: () =>
    import('@/pages/demo-sign-in').then((m) => ({
      Component: () => (
        <GuestOnly>
          <m.DemoSignInPage />
        </GuestOnly>
      ),
    })),
};

/**
 * Every page is a lazy route: its code is a separate chunk loaded on first visit (code splitting).
 * Role rules follow the UX specification, section 3.3.
 */
export const routes: RouteObject[] = [
  {
    path: paths.signIn,
    errorElement: <RouteError />,
    element: (
      <GuestOnly>
        <SignInRoute />
      </GuestOnly>
    ),
  },
  ...(env.useMockApi || import.meta.env.MODE === 'test' ? [demoSignInRoute] : []),
  {
    element: <AppFrame />,
    errorElement: <RouteError />,
    children: [
      { index: true, element: <SignedInRedirect /> },
      {
        path: 'projects',
        lazy: () => import('@/pages/projects').then((m) => ({ Component: m.ProjectsPage })),
      },
      {
        path: 'projects/:projectId',
        children: [
          { index: true, element: <Navigate to="problems" replace /> },
          {
            path: 'problems',
            lazy: () => import('@/pages/problems').then((m) => ({ Component: m.ProblemsPage })),
            children: [
              {
                path: ':problemId',
                lazy: () => import('@/pages/problems').then((m) => ({ Component: m.ProblemPane })),
              },
            ],
          },
          {
            path: 'live',
            lazy: () => import('@/pages/live').then((m) => ({ Component: m.LivePage })),
          },
          {
            path: 'suggestions',
            lazy: () => import('@/pages/suggestions').then((m) => ({ Component: m.SuggestionsPage })),
          },
          {
            path: 'fix-plan',
            lazy: () => import('@/pages/fix-plan').then((m) => ({ Component: m.FixPlanPage })),
          },
          {
            path: 'suggestions/:suggestionId/verify',
            lazy: () =>
              import('@/pages/verify').then((m) => ({
                Component: () => (
                  <RequireAccess rule={{ roles: ['DEVELOPER', 'TECH_LEAD', 'DBA'] }}>
                    <m.VerifyPage />
                  </RequireAccess>
                ),
              })),
          },
          {
            path: 'verifications',
            lazy: () => import('@/pages/verifications').then((m) => ({ Component: m.VerificationsPage })),
          },
          {
            path: 'versions',
            lazy: () => import('@/pages/versions').then((m) => ({ Component: m.VersionsPage })),
          },
          {
            path: 'report',
            lazy: () => import('@/pages/report').then((m) => ({ Component: m.ReportPage })),
          },
          {
            path: 'verifications/:verificationId',
            lazy: () => import('@/pages/verification').then((m) => ({ Component: m.VerificationPage })),
          },
          {
            path: 'settings',
            lazy: () => import('@/pages/settings').then((m) => ({ Component: m.SettingsPage })),
          },
          {
            path: 'settings/connection',
            lazy: () => import('@/pages/settings').then((m) => ({ Component: m.ConnectionPage })),
          },
          {
            path: 'settings/database-copies',
            lazy: () => import('@/pages/settings').then((m) => ({ Component: m.SnapshotsPage })),
          },
          {
            path: 'settings/members',
            lazy: () => import('@/pages/settings').then((m) => ({ Component: m.MembersPage })),
          },
          {
            path: 'settings/repository',
            lazy: () => import('@/pages/settings').then((m) => ({ Component: m.RepositoryPage })),
          },
        ],
      },
      {
        path: 'problem-types/:type?',
        lazy: () => import('@/pages/problem-types').then((m) => ({ Component: m.ProblemTypesPage })),
      },
      {
        path: 'profile',
        lazy: () => import('@/pages/profile').then((m) => ({ Component: m.ProfilePage })),
      },
      {
        path: 'settings/display',
        lazy: () => import('@/pages/display-settings').then((m) => ({ Component: m.DisplaySettingsPage })),
      },
      {
        path: 'admin',
        element: <AdminGuard />,
        children: [
          { index: true, element: <Navigate to="users" replace /> },
          { path: 'users', lazy: () => import('@/pages/admin').then((m) => ({ Component: m.UsersPage })) },
          {
            path: 'projects',
            lazy: () => import('@/pages/admin').then((m) => ({ Component: m.AdminProjectsPage })),
          },
          {
            path: 'assistant',
            lazy: () => import('@/pages/admin').then((m) => ({ Component: m.AssistantSettingsPage })),
          },
        ],
      },
      {
        path: 'access-denied',
        lazy: () => import('@/pages/system').then((m) => ({ Component: m.AccessDeniedPage })),
      },
      { path: '*', element: <NotFoundPage /> },
    ],
  },
];
