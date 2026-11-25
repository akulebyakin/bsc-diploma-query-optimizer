import { readCsrfCookie } from './client';

/**
 * Sign-in and sign-out with Keycloak through the API service (ADR 0019, backend for frontend). Both happen outside
 * the JSON API and leave the single page application for a full page load, so they are not calls of the API client.
 * The static demo has no server: it registers its own gateway (src/mocks/identity.ts) that stands in for Keycloak.
 */
export interface IdentityGateway {
  /** Where "Continue to sign in" goes: an address outside the application (full page load) or a route inside it. */
  readonly signIn: { kind: 'external'; href: string } | { kind: 'route'; to: string };
  /** Ends the session. The server gateway leaves the page; the demo gateway returns when the session is gone. */
  signOut(): void;
}

/** Spring Security's authorization request for the Keycloak client registration (outside /api/v1). */
export const SIGN_IN_URL = '/oauth2/authorization/keycloak';
/** Spring Security's logout; the API service also ends the Keycloak session (OIDC RP-initiated logout). */
export const SIGN_OUT_URL = '/logout';

const NEXT_KEY = 'qopt.signIn.next';
const SIGNED_OUT_KEY = 'qopt.signedOut';

function storage(): Storage | null {
  try {
    return window.sessionStorage;
  } catch {
    return null;
  }
}

/** Keeps the page the user asked for across the round trip to Keycloak (the server returns to the application). */
export function rememberNextPage(next: string | null): void {
  if (next) storage()?.setItem(NEXT_KEY, next);
  else storage()?.removeItem(NEXT_KEY);
}

export function rememberedNextPage(): string | null {
  return storage()?.getItem(NEXT_KEY) ?? null;
}

export function forgetNextPage(): void {
  storage()?.removeItem(NEXT_KEY);
}

/** True once after a sign-out that left the page, so the sign-in page can show I-01 after the reload. */
export function takeSignedOutMark(): boolean {
  const marked = storage()?.getItem(SIGNED_OUT_KEY) === '1';
  if (marked) storage()?.removeItem(SIGNED_OUT_KEY);
  return marked;
}

/** POST /logout as a form submission: the CSRF token goes in the `_csrf` field, the browser follows the redirects. */
export function submitSignOutForm(doc: Document = document): void {
  storage()?.setItem(SIGNED_OUT_KEY, '1');
  const form = doc.createElement('form');
  form.method = 'post';
  form.action = SIGN_OUT_URL;
  form.hidden = true;
  const token = readCsrfCookie(doc.cookie);
  if (token) {
    const field = doc.createElement('input');
    field.type = 'hidden';
    field.name = '_csrf';
    field.value = token;
    form.append(field);
  }
  doc.body.append(form);
  form.submit();
}

export const serverIdentity: IdentityGateway = {
  signIn: { kind: 'external', href: SIGN_IN_URL },
  signOut: () => submitSignOutForm(),
};

let current: IdentityGateway = serverIdentity;

export function identityGateway(): IdentityGateway {
  return current;
}

/** Called once at start by the demo build and by the unit tests, which run on the mock API. */
export function setIdentityGateway(gateway: IdentityGateway): void {
  current = gateway;
}
