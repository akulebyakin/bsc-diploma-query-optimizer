/**
 * Stand-in for Keycloak in the static demo and the tests (ADR 0019). The real sign-in is a full page load to
 * /oauth2/authorization/keycloak and the real sign-out a form POST to /logout; neither exists without a server, so
 * the demo opens its own sign-in page (route /demo-sign-in) and keeps the "session" in sessionStorage, which the
 * mock API reads like the SESSION cookie.
 */
import type { IdentityGateway } from '@/shared/api';
import { paths } from '@/shared/config/routes';
import { DEMO_PASSWORD } from './data';
import { db, SESSION_KEY } from './db';

/**
 * - `invalid`: wrong e-mail or password; Keycloak keeps the user on its page (ERR-01).
 * - `deactivated`: Keycloak accepts the password, the platform refuses the account and sends the browser to
 *   /sign-in?error=ACCOUNT_DEACTIVATED (ERR-02).
 */
export type DemoSignInResult = 'ok' | 'invalid' | 'deactivated';

export function demoSignIn(email: string, password: string): DemoSignInResult {
  const user = db.users.find((u) => u.email.toLowerCase() === email.trim().toLowerCase());
  if (!user || password !== DEMO_PASSWORD) return 'invalid';
  if (!user.active) return 'deactivated';
  user.lastSignInAt = new Date().toISOString();
  sessionStorage.setItem(SESSION_KEY, String(user.id));
  return 'ok';
}

export const demoIdentity: IdentityGateway = {
  signIn: { kind: 'route', to: paths.demoSignIn },
  signOut: () => sessionStorage.removeItem(SESSION_KEY),
};
