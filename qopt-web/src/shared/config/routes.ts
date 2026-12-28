/** Every address of the application in one place, so links and guards cannot drift apart. */
export const paths = {
  signIn: '/sign-in',
  /** Demo stand-in for the Keycloak login page (mock API builds only, ADR 0019). */
  demoSignIn: '/demo-sign-in',
  projects: '/projects',
  problems: (projectId: number | string) => `/projects/${projectId}/problems`,
  problem: (projectId: number | string, problemId: number | string) =>
    `/projects/${projectId}/problems/${problemId}`,
  /** Every kind of problem the platform finds (ADR 0084); open to guests, not bound to a project. */
  problemTypes: '/problem-types',
  problemType: (type: string) => `/problem-types/${type}`,
  suggestions: (projectId: number | string) => `/projects/${projectId}/suggestions`,
  /** The fixes chosen for the next change of the code (SCR-19, ADR 0091). */
  fixPlan: (projectId: number | string) => `/projects/${projectId}/fix-plan`,
  /** The fixes that work live (ADR 0110). */
  fixed: (projectId: number | string) => `/projects/${projectId}/fixed`,
  verify: (projectId: number | string, suggestionId: number | string) =>
    `/projects/${projectId}/suggestions/${suggestionId}/verify`,
  verifications: (projectId: number | string) => `/projects/${projectId}/verifications`,
  verification: (projectId: number | string, verificationId: number | string) =>
    `/projects/${projectId}/verifications/${verificationId}`,
  /** Request times per endpoint (ADR 0076), opened by the connection badge. */
  live: (projectId: number | string) => `/projects/${projectId}/live`,
  /** Two versions of the application compared (ADR 0090). */
  versions: (projectId: number | string) => `/projects/${projectId}/versions`,
  report: (projectId: number | string) => `/projects/${projectId}/report`,
  /** One page with a row per setting; the addresses below open their row (ADR 0109). */
  settings: (projectId: number | string) => `/projects/${projectId}/settings`,
  connection: (projectId: number | string) => `/projects/${projectId}/settings/connection`,
  snapshots: (projectId: number | string) => `/projects/${projectId}/settings/database-copies`,
  members: (projectId: number | string) => `/projects/${projectId}/settings/members`,
  repository: (projectId: number | string) => `/projects/${projectId}/settings/repository`,
  /** The own account: name, e-mail, roles; the name can be changed (ADR 0056). */
  profile: '/profile',
  adminUsers: '/admin/users',
  adminProjects: '/admin/projects',
  adminAssistant: '/admin/assistant',
  accessDenied: '/access-denied',
  notFound: '/not-found',
} as const;
