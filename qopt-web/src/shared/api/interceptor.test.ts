import { describe, expect, it } from 'vitest';
import { ApiError, type ErrorCode } from './errors';
import { classifyApiError } from './interceptor';

const err = (status: number, code: ErrorCode = 'INTERNAL') => new ApiError(status, { status, code });

describe('classifyApiError', () => {
  it('sends a guest to sign in when a request returns 401', () => {
    expect(classifyApiError(err(401), { kind: 'query', path: '/projects' })).toEqual({ type: 'sign-in' });
  });

  it('ignores 401 of the session check, which is the normal answer for a guest', () => {
    expect(classifyApiError(err(401), { kind: 'query', path: '/session' })).toEqual({ type: 'none' });
    expect(classifyApiError(err(401, 'INVALID_CREDENTIALS'), { kind: 'mutation', path: '/session' })).toEqual(
      {
        type: 'none',
      },
    );
  });

  it('opens the access denied page for 403 on a page load', () => {
    expect(classifyApiError(err(403), { kind: 'query', path: '/users' })).toEqual({ type: 'access-denied' });
  });

  it('shows a toast for 403 on an action, keeping the user on the page', () => {
    expect(classifyApiError(err(403), { kind: 'mutation', path: '/users' })).toEqual({
      type: 'toast',
      message: expect.stringContaining('You do not have permission') as string,
    });
  });

  it('opens the not found page for 404 on a page load', () => {
    expect(classifyApiError(err(404), { kind: 'query', path: '/problems/99' })).toEqual({
      type: 'not-found',
    });
  });

  it('shows ERR-19 with the reference for a server error on an action', () => {
    const e = new ApiError(500, { status: 500, code: 'INTERNAL', reference: '7F3A-21C9' });
    expect(classifyApiError(e, { kind: 'mutation', path: '/projects' })).toEqual({
      type: 'toast',
      message:
        'Something went wrong on our side. Try again in a minute. If it happens again, give your administrator this reference: 7F3A-21C9.',
    });
  });

  it('leaves a server error on a page load to the page, which shows ERR-11 in place', () => {
    expect(classifyApiError(err(500), { kind: 'query', path: '/projects/1/problems' })).toEqual({
      type: 'inline',
    });
  });

  it('reports a lost connection for network failures', () => {
    expect(
      classifyApiError(new ApiError(0, { status: 0, code: 'NETWORK' }), { kind: 'query', path: '/x' }),
    ).toEqual({
      type: 'connection-lost',
    });
  });

  it('leaves validation and conflict errors to the form that caused them', () => {
    expect(classifyApiError(err(422), { kind: 'mutation', path: '/projects' })).toEqual({ type: 'none' });
    expect(classifyApiError(err(409), { kind: 'mutation', path: '/projects' })).toEqual({ type: 'none' });
  });
});
