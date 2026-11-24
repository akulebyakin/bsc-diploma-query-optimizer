import { env } from '@/shared/config/env';
import { logger } from '@/shared/lib/logger';
import { createApiClient, readCsrfCookie } from './client';
import { useConnectionStore } from './connection-store';

/** The one API client of the application. */
export const api = createApiClient({
  baseUrl: env.apiBaseUrl,
  getCsrfToken: () => readCsrfCookie(),
  onError: (error, request) => {
    if (error.status === 0) useConnectionStore.getState().setLost(true);
    if (error.status === 0 || error.status >= 500) {
      logger.error('API call failed', {
        method: request.method,
        path: request.path,
        status: error.status,
        code: error.code,
      });
    }
  },
});
