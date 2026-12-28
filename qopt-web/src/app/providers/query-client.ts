import { MutationCache, QueryCache, QueryClient } from '@tanstack/react-query';
import { useSessionStore } from '@/entities/session';
import { classifyApiError, isApiError, useConnectionStore, type ErrorContext } from '@/shared/api';
import { logger } from '@/shared/lib/logger';
import { usePageErrorStore } from '@/shared/lib/page-error-store';
import { toast } from '@/shared/ui';

/**
 * Global error handling of API calls (the interceptor's decision, carried out here):
 * 401 -> sign in with I-02, 403 -> "Access denied", 404 -> "Not found", 5xx -> ERR-11 in place or ERR-19 toast,
 * network -> ERR-13 banner. Calls marked `handlesErrors` show their own messages (forms).
 */
export function handleApiError(error: unknown, kind: ErrorContext['kind'], handlesErrors: boolean): void {
  if (!isApiError(error)) {
    logger.error('Unexpected error in a data call', {
      message: error instanceof Error ? error.message : String(error),
    });
    return;
  }
  const action = classifyApiError(error, { kind, path: error.request?.path ?? '' });
  if (action.type === 'sign-in') {
    if (useSessionStore.getState().status === 'signed-in') useSessionStore.getState().setGuest('expired');
    return;
  }
  if (action.type === 'connection-lost') {
    useConnectionStore.getState().setLost(true);
    return;
  }
  if (action.type === 'updating') {
    useConnectionStore.getState().setUpdating(true);
    return;
  }
  if (handlesErrors) return;
  switch (action.type) {
    case 'access-denied':
      usePageErrorStore.getState().set('access-denied');
      break;
    case 'not-found':
      usePageErrorStore.getState().set('not-found');
      break;
    case 'toast':
      toast.error(action.message);
      break;
    default:
      break;
  }
}

export function createQueryClient(): QueryClient {
  return new QueryClient({
    queryCache: new QueryCache({
      onError: (error, query) => handleApiError(error, 'query', Boolean(query.meta?.handlesErrors)),
      onSuccess: () => {
        const connection = useConnectionStore.getState();
        if (connection.lost) connection.setLost(false);
        if (connection.updating) connection.setUpdating(false);
      },
    }),
    mutationCache: new MutationCache({
      onError: (error, _vars, _ctx, mutation) =>
        handleApiError(error, 'mutation', Boolean(mutation.meta?.handlesErrors)),
    }),
    defaultOptions: {
      queries: {
        staleTime: 15_000,
        refetchOnWindowFocus: false,
        // Retry only lost connections and server errors, never 4xx.
        retry: (count, error) =>
          isApiError(error) && (error.status === 0 || error.status >= 500) && count < 1,
      },
    },
  });
}
