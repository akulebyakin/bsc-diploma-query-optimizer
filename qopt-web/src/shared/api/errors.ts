import type { components } from './schema.gen';

export type ProblemDetails = components['schemas']['Problem'];
export type ErrorCode = ProblemDetails['code'] | 'NETWORK' | 'UPDATING';
/** Error body as received: every field optional, plus the client-side codes NETWORK and UPDATING. */
export type ProblemBody = Omit<Partial<ProblemDetails>, 'code'> & { code?: ErrorCode };

/** Error of one API call: HTTP status (0 = no response) and the RFC 9457 body of the platform. */
export class ApiError extends Error {
  readonly status: number;
  readonly code: ErrorCode;
  readonly problem: ProblemBody;
  /** Set by the client: which call failed (used by the interceptor and the logger). */
  request?: { method: string; path: string };

  constructor(status: number, problem: ProblemBody) {
    super(`API ${status} ${problem.code ?? ''}`.trim());
    this.name = 'ApiError';
    this.status = status;
    this.code = problem.code ?? codeForStatus(status);
    this.problem = problem;
  }

  fieldError(field: string): string | undefined {
    return this.problem.fieldErrors?.find((f) => f.field === field)?.code;
  }
}

export function codeForStatus(status: number): ErrorCode {
  if (status === 0) return 'NETWORK';
  if (status === 401) return 'UNAUTHENTICATED';
  if (status === 403) return 'FORBIDDEN';
  if (status === 404) return 'NOT_FOUND';
  if (status === 422) return 'VALIDATION_FAILED';
  return 'INTERNAL';
}

export function isApiError(value: unknown): value is ApiError {
  return value instanceof ApiError;
}

/** Reference of a server error (5xx) to quote to the administrator; undefined for any other failure. */
export function serverErrorReference(value: unknown): string | undefined {
  if (!isApiError(value) || value.status < 500 || value.code === 'UPDATING') return undefined;
  return value.problem.reference ?? 'not available';
}
