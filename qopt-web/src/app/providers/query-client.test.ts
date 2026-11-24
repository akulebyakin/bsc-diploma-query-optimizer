import { http, HttpResponse } from 'msw';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { server } from '@/mocks/server';
import { useSessionStore } from '@/entities/session';
import { api, ApiError, useConnectionStore } from '@/shared/api';
import { ERR } from '@/shared/config/messages';
import { logger, type LogEntry } from '@/shared/lib/logger';
import { usePageErrorStore } from '@/shared/lib/page-error-store';
import { useToastStore } from '@/shared/ui';
import { createQueryClient, handleApiError } from './query-client';

function apiError(status: number, path = '/projects', extra: Record<string, unknown> = {}): ApiError {
  const error = new ApiError(status, { status, ...extra });
  error.request = { method: 'GET', path };
  return error;
}

const toasts = () => useToastStore.getState().toasts.map((t) => t.message);

describe('handleApiError (global interceptor, UX spec section 7)', () => {
  let entries: LogEntry[];
  let unsubscribe: () => void;
  beforeEach(() => {
    entries = [];
    unsubscribe = logger.subscribe((e) => entries.push(e));
    vi.spyOn(console, 'error').mockImplementation(() => undefined);
  });
  afterEach(() => {
    unsubscribe();
    vi.restoreAllMocks();
  });

  it('logs an error that is not an API error and changes nothing else', () => {
    handleApiError(new TypeError('x is undefined'), 'query', false);
    expect(entries[0]).toMatchObject({ level: 'error', context: { message: 'x is undefined' } });
    handleApiError('plain', 'query', false);
    expect(entries[1]?.context).toEqual({ message: 'plain' });
    expect(toasts()).toEqual([]);
  });

  it('ends a signed-in session on 401 with the notice "expired"', () => {
    useSessionStore
      .getState()
      .setUser({ id: 1, displayName: 'D. K.', email: 'd@example.org', roles: ['DEVELOPER'] });
    handleApiError(apiError(401), 'query', true);
    expect(useSessionStore.getState()).toMatchObject({ status: 'guest', notice: 'expired' });
  });

  it('leaves a guest alone on 401', () => {
    useSessionStore.getState().setGuest();
    handleApiError(apiError(401), 'query', false);
    expect(useSessionStore.getState().notice).toBeNull();
  });

  it('turns the connection banner on for a network failure, even for calls that handle their errors', () => {
    handleApiError(apiError(0), 'mutation', true);
    expect(useConnectionStore.getState().lost).toBe(true);
  });

  it('marks the page as "access denied" or "not found" for failed page loads', () => {
    handleApiError(apiError(403), 'query', false);
    expect(usePageErrorStore.getState().error).toBe('access-denied');
    handleApiError(apiError(404), 'query', false);
    expect(usePageErrorStore.getState().error).toBe('not-found');
  });

  it('shows a toast for failed actions and nothing for calls that show their own message', () => {
    handleApiError(apiError(404), 'mutation', true);
    expect(toasts()).toEqual([]);
    handleApiError(apiError(404), 'mutation', false);
    handleApiError(apiError(500, '/x', { reference: 'R-7' }), 'mutation', false);
    expect(toasts()).toEqual([ERR.ERR18, ERR.ERR19('R-7')]);
  });

  it('leaves a server error of a page load to the page', () => {
    handleApiError(apiError(500), 'query', false);
    expect(toasts()).toEqual([]);
    expect(usePageErrorStore.getState().error).toBeNull();
  });
});

describe('createQueryClient', () => {
  it('retries a server error once but never a client error', () => {
    const retry = createQueryClient().getDefaultOptions().queries?.retry as (
      n: number,
      e: unknown,
    ) => boolean;
    expect(retry(0, apiError(503))).toBe(true);
    expect(retry(1, apiError(503))).toBe(false);
    expect(retry(0, apiError(0))).toBe(true);
    expect(retry(0, apiError(404))).toBe(false);
    expect(retry(0, new Error('other'))).toBe(false);
  });

  it('clears the connection banner after the next successful query', async () => {
    useConnectionStore.getState().setLost(true);
    // any successful answer counts; stubbed here so the test does not depend on the mock API's session rules
    server.use(http.get('*/api/v1/roles', () => HttpResponse.json([])));
    const client = createQueryClient();
    await client.query({ queryKey: ['roles'], queryFn: () => api.get('/roles') });
    expect(useConnectionStore.getState().lost).toBe(false);
  });

  it('logs a network failure of the API client with method, path and code', async () => {
    const entries: LogEntry[] = [];
    const unsubscribe = logger.subscribe((e) => entries.push(e));
    vi.spyOn(console, 'error').mockImplementation(() => undefined);
    server.use(http.get('*/api/v1/roles', () => HttpResponse.error()));
    await expect(api.get('/roles')).rejects.toMatchObject({ status: 0, code: 'NETWORK' });
    expect(entries[0]).toMatchObject({
      level: 'error',
      context: { method: 'GET', path: '/roles', status: 0, code: 'NETWORK' },
    });
    expect(useConnectionStore.getState().lost).toBe(true);
    unsubscribe();
    vi.restoreAllMocks();
  });
});
