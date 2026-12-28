import { ERR } from '@/shared/config/messages';
import type { ApiError } from './errors';

export interface ErrorContext {
  /** query = loading data for a page; mutation = an action the user started. */
  kind: 'query' | 'mutation';
  path: string;
}

export type ErrorAction =
  | { type: 'none' }
  | { type: 'inline' }
  | { type: 'sign-in' }
  | { type: 'access-denied' }
  | { type: 'not-found' }
  | { type: 'connection-lost' }
  | { type: 'updating' }
  | { type: 'toast'; message: string };

/**
 * Decides what the application does with a failed API call (UX specification section 7). Pure, so it is unit
 * tested; app/providers/ApiErrorBridge carries out the action (navigation, toast, connection banner, logging).
 */
export function classifyApiError(error: ApiError, context: ErrorContext): ErrorAction {
  if (error.status === 0) return { type: 'connection-lost' };
  if (error.code === 'UPDATING') return { type: 'updating' };
  // 401 UNAUTHENTICATED: no session or it ended (ADR 0019). The client opens SCR-01 with I-02 and keeps the page
  // for the return; a guest's session check gets 204, not 401, so every 401 means "sign in again".
  if (error.status === 401) return { type: 'sign-in' };
  if (error.status === 403) {
    return context.kind === 'query' ? { type: 'access-denied' } : { type: 'toast', message: ERR.ERR17 };
  }
  if (error.status === 404) {
    return context.kind === 'query' ? { type: 'not-found' } : { type: 'toast', message: ERR.ERR18 };
  }
  if (error.status >= 500) {
    if (context.kind === 'query') return { type: 'inline' };
    return { type: 'toast', message: ERR.ERR19(error.problem.reference ?? 'not available') };
  }
  return { type: 'none' };
}
