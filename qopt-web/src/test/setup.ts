import '@testing-library/jest-dom/vitest';
import { cleanup, configure } from '@testing-library/react';
import { afterAll, afterEach, beforeAll, beforeEach } from 'vitest';
import { useSessionStore } from '@/entities/session';
import { TOUR_STORAGE_KEY, useTourStore } from '@/features/product-tour';
import { useConnectionStore } from '@/shared/api';
import { DISPLAY_DEFAULTS, useDisplayStore } from '@/shared/lib/display';
import { usePageErrorStore } from '@/shared/lib/page-error-store';
import { useToastStore } from '@/shared/ui';
import { setIdentityGateway } from '@/shared/api';
import { db, resetMockDb } from '@/mocks/db';
import { demoIdentity } from '@/mocks/identity';
import { server } from '@/mocks/server';

// Lazy routes are transformed on first use; give findBy* queries more than the default second.
configure({ asyncUtilTimeout: 4000 });

// jsdom has no matchMedia; components ask for the reduced-motion and wide-window queries.
if (!('matchMedia' in window) || typeof window.matchMedia !== 'function') {
  Object.defineProperty(window, 'matchMedia', {
    writable: true,
    value: (query: string) => ({
      matches: query.includes('min-width'),
      media: query,
      onchange: null,
      addEventListener: () => undefined,
      removeEventListener: () => undefined,
      addListener: () => undefined,
      removeListener: () => undefined,
      dispatchEvent: () => false,
    }),
  });
}

// jsdom has no ResizeObserver; the chart container of Recharts subscribes to it.
if (typeof window.ResizeObserver === 'undefined') {
  window.ResizeObserver = class {
    observe(): void {}
    unobserve(): void {}
    disconnect(): void {}
  };
}

// The data router builds a Request with the AbortSignal of jsdom, which the Request of Node (undici) rejects.
// Outside a browser the signal is not needed for routing, so a foreign signal is left out of the Request.
const NodeRequest = globalThis.Request;
function acceptsSignal(signal: AbortSignal): boolean {
  try {
    new NodeRequest('http://localhost/', { signal });
    return true;
  } catch {
    return false;
  }
}
globalThis.Request = class extends NodeRequest {
  constructor(input: RequestInfo | URL, init?: RequestInit) {
    if (init?.signal && !acceptsSignal(init.signal)) {
      const rest = { ...init };
      delete rest.signal;
      super(input, rest);
    } else {
      super(input, init);
    }
  }
};

// The tests run on the mock API, so sign-in and sign-out go through the demo stand-in for Keycloak (ADR 0019).
setIdentityGateway(demoIdentity);

beforeAll(() => server.listen({ onUnhandledRequest: 'error' }));
// The first-visit tour (ADR 0056) would cover every page; the demo users have seen it, except in its own tests.
beforeEach(() => localStorage.setItem(TOUR_STORAGE_KEY, JSON.stringify(db.users.map((u) => u.id))));
afterEach(() => {
  cleanup();
  server.resetHandlers();
  resetMockDb();
  // Before clearing storage: the display store saves itself on every change.
  useDisplayStore.setState(DISPLAY_DEFAULTS);
  sessionStorage.clear();
  localStorage.clear();
  // Global client state lives in module-level stores: reset them so no test sees another test's state.
  useSessionStore.setState({ status: 'unknown', user: null, notice: null });
  useToastStore.setState({ toasts: [] });
  useConnectionStore.setState({ lost: false });
  usePageErrorStore.setState({ error: null });
  useTourStore.setState({ open: false, step: 0 });
  // jsdom keeps one document per file: a title set by one test must not be read by the next.
  document.title = '';
});
afterAll(() => server.close());
