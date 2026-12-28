import { ApiError, codeForStatus, type ProblemBody } from './errors';

export type QueryValue = string | number | boolean | undefined | null;

export interface RequestContext {
  method: 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE';
  path: string;
}

export interface ApiClientOptions {
  /** Base URL of the JSON API, from VITE_API_BASE_URL (shared/config/env.ts). */
  baseUrl: string;
  fetchImpl?: typeof fetch;
  /** CSRF token for state-changing requests; read from the XSRF-TOKEN cookie, never stored by the client. */
  getCsrfToken?: () => string | null;
  /** Interceptor: sees every failed call before the caller does (401, 403, 404, 5xx, network). */
  onError?: (error: ApiError, request: RequestContext) => void;
}

export interface RequestOptions {
  query?: Record<string, QueryValue>;
  signal?: AbortSignal;
}

export interface ApiClient {
  get<T>(path: string, options?: RequestOptions): Promise<T>;
  post<T>(path: string, body?: unknown, options?: RequestOptions): Promise<T>;
  patch<T>(path: string, body: unknown, options?: RequestOptions): Promise<T>;
  put<T>(path: string, body: unknown, options?: RequestOptions): Promise<T>;
  delete<T = void>(path: string, options?: RequestOptions): Promise<T>;
}

function buildUrl(baseUrl: string, path: string, query?: Record<string, QueryValue>): string {
  const params = new URLSearchParams();
  for (const [key, value] of Object.entries(query ?? {})) {
    if (value === undefined || value === null || value === '') continue;
    params.append(key, String(value));
  }
  const search = params.toString();
  return `${baseUrl.replace(/\/$/, '')}${path}${search ? `?${search}` : ''}`;
}

async function readProblem(response: Response): Promise<ProblemBody> {
  const type = response.headers.get('Content-Type') ?? '';
  if (type.includes('json')) {
    try {
      return (await response.json()) as ProblemBody;
    } catch {
      // body is not valid JSON: fall through to a code derived from the status
    }
  }
  // The platform answers in JSON. Another body comes from the web server in front of it while a new version starts.
  const code = [404, 502, 503, 504].includes(response.status) ? 'UPDATING' : codeForStatus(response.status);
  return { status: response.status, code };
}

/** One fetch wrapper for the whole application: typed results, problem details, interceptor hook. */
export function createApiClient(options: ApiClientOptions): ApiClient {
  const fetchImpl = options.fetchImpl ?? ((...args: Parameters<typeof fetch>) => fetch(...args));

  async function request<T>(
    method: RequestContext['method'],
    path: string,
    body: unknown,
    opts: RequestOptions = {},
  ): Promise<T> {
    const headers = new Headers({ Accept: 'application/json' });
    // A Blob goes as it is (parts of a file upload), everything else as JSON.
    const binary = body instanceof Blob;
    if (body !== undefined)
      headers.set('Content-Type', binary ? 'application/octet-stream' : 'application/json');
    if (method !== 'GET') {
      const token = options.getCsrfToken?.();
      if (token) headers.set('X-XSRF-TOKEN', token);
    }
    const context: RequestContext = { method, path };

    let response: Response;
    try {
      response = await fetchImpl(buildUrl(options.baseUrl, path, opts.query), {
        method,
        headers,
        body: body === undefined ? null : binary ? body : JSON.stringify(body),
        credentials: 'same-origin',
        signal: opts.signal ?? null,
      });
    } catch (cause) {
      if (cause instanceof DOMException && cause.name === 'AbortError') throw cause;
      const error = new ApiError(0, { status: 0, code: 'NETWORK' });
      error.request = context;
      options.onError?.(error, context);
      throw error;
    }

    if (!response.ok) {
      const error = new ApiError(response.status, await readProblem(response));
      error.request = context;
      options.onError?.(error, context);
      throw error;
    }
    if (response.status === 204) return undefined as T;
    return (await response.json()) as T;
  }

  return {
    get: (path, opts) => request('GET', path, undefined, opts),
    post: (path, body, opts) => request('POST', path, body, opts),
    patch: (path, body, opts) => request('PATCH', path, body, opts),
    put: (path, body, opts) => request('PUT', path, body, opts),
    delete: (path, opts) => request('DELETE', path, undefined, opts),
  };
}

/** Reads the CSRF cookie the platform sets (Spring Security CookieCsrfTokenRepository). */
export function readCsrfCookie(cookie: string = document.cookie): string | null {
  const match = /(?:^|;\s*)XSRF-TOKEN=([^;]+)/.exec(cookie);
  return match?.[1] ? decodeURIComponent(match[1]) : null;
}
