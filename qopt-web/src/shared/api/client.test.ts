import { describe, expect, it, vi } from 'vitest';
import { ApiError } from './errors';
import { createApiClient } from './client';

function jsonResponse(body: unknown, status = 200, type = 'application/json') {
  return new Response(JSON.stringify(body), { status, headers: { 'Content-Type': type } });
}

describe('createApiClient', () => {
  it('joins the base URL, the path and the defined query parameters', async () => {
    const fetchImpl = vi.fn().mockResolvedValue(jsonResponse([]));
    const api = createApiClient({ baseUrl: '/api/v1', fetchImpl });

    await api.get('/projects/1/problems', { query: { endpoint: 'GET /owners', type: undefined, q: '' } });

    expect(fetchImpl).toHaveBeenCalledOnce();
    const [url] = fetchImpl.mock.calls[0] as [string];
    expect(url).toBe('/api/v1/projects/1/problems?endpoint=GET+%2Fowners');
  });

  it('returns the parsed JSON body of a successful response', async () => {
    const api = createApiClient({
      baseUrl: '/api',
      fetchImpl: vi.fn().mockResolvedValue(jsonResponse({ id: 7 })),
    });

    await expect(api.get<{ id: number }>('/x')).resolves.toEqual({ id: 7 });
  });

  it('returns undefined for 204 No Content', async () => {
    const api = createApiClient({
      baseUrl: '/api',
      fetchImpl: vi.fn().mockResolvedValue(new Response(null, { status: 204 })),
    });

    await expect(api.delete('/things/1')).resolves.toBeUndefined();
  });

  it('sends JSON bodies and the CSRF token on state-changing requests only', async () => {
    const fetchImpl = vi.fn().mockImplementation(() => Promise.resolve(jsonResponse({})));
    const api = createApiClient({ baseUrl: '/api', fetchImpl, getCsrfToken: () => 'csrf-123' });

    await api.post('/projects', { name: 'Spring PetClinic' });
    await api.get('/projects');

    const [, postInit] = fetchImpl.mock.calls[0] as [string, RequestInit];
    const postHeaders = new Headers(postInit.headers);
    expect(postInit.method).toBe('POST');
    expect(postInit.body).toBe('{"name":"Spring PetClinic"}');
    expect(postHeaders.get('Content-Type')).toBe('application/json');
    expect(postHeaders.get('X-XSRF-TOKEN')).toBe('csrf-123');
    expect(postInit.credentials).toBe('same-origin');

    const [, getInit] = fetchImpl.mock.calls[1] as [string, RequestInit];
    expect(new Headers(getInit.headers).has('X-XSRF-TOKEN')).toBe(false);
  });

  it('sends PATCH with a JSON body and the CSRF token', async () => {
    const fetchImpl = vi.fn().mockImplementation(() => Promise.resolve(jsonResponse({ id: 1 })));
    const api = createApiClient({ baseUrl: '/api', fetchImpl, getCsrfToken: () => 'csrf-123' });

    await api.patch('/users/1', { active: false });

    const [url, init] = fetchImpl.mock.calls[0] as [string, RequestInit];
    expect(url).toBe('/api/users/1');
    expect(init.method).toBe('PATCH');
    expect(init.body).toBe('{"active":false}');
    expect(new Headers(init.headers).get('X-XSRF-TOKEN')).toBe('csrf-123');
  });

  it('throws an ApiError with the problem details of an error response', async () => {
    const api = createApiClient({
      baseUrl: '/api',
      fetchImpl: vi
        .fn()
        .mockResolvedValue(
          jsonResponse({ status: 409, code: 'PROJECT_NAME_TAKEN' }, 409, 'application/problem+json'),
        ),
    });

    const error = await api.post('/projects', { name: 'x' }).catch((e: unknown) => e);

    expect(error).toBeInstanceOf(ApiError);
    expect(error).toMatchObject({ status: 409, code: 'PROJECT_NAME_TAKEN' });
  });

  it('takes an answer that is not JSON for the web server during an update', async () => {
    const api = createApiClient({
      baseUrl: '/api',
      fetchImpl: vi.fn().mockResolvedValue(new Response('<html>', { status: 503 })),
    });

    await expect(api.get('/x')).rejects.toMatchObject({ status: 503, code: 'UPDATING' });
  });

  it('turns a network failure into an ApiError with status 0', async () => {
    const api = createApiClient({
      baseUrl: '/api',
      fetchImpl: vi.fn().mockRejectedValue(new TypeError('Failed')),
    });

    await expect(api.get('/x')).rejects.toMatchObject({ status: 0, code: 'NETWORK' });
  });

  it('passes every ApiError to the interceptor before rethrowing it', async () => {
    const onError = vi.fn();
    const api = createApiClient({
      baseUrl: '/api',
      onError,
      fetchImpl: vi.fn().mockResolvedValue(jsonResponse({ status: 401, code: 'UNAUTHENTICATED' }, 401)),
    });

    await api.get('/projects').catch(() => undefined);

    expect(onError).toHaveBeenCalledWith(
      expect.objectContaining({ status: 401 }),
      expect.objectContaining({ method: 'GET', path: '/projects' }),
    );
  });

  it('does not report an aborted request as an error', async () => {
    const onError = vi.fn();
    const abort = new DOMException('aborted', 'AbortError');
    const api = createApiClient({ baseUrl: '/api', onError, fetchImpl: vi.fn().mockRejectedValue(abort) });

    await expect(api.get('/x')).rejects.toBe(abort);
    expect(onError).not.toHaveBeenCalled();
  });
});
