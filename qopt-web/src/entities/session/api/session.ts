import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useCallback, useEffect } from 'react';
import { api, identityGateway, takeSignedOutMark, type CurrentUser } from '@/shared/api';
import { useSessionStore } from '../model/store';

export const sessionKey = ['session'] as const;

// 200 = signed in, 204 = guest (undefined); null keeps the query defined for TanStack Query.
const fetchSession = async ({ signal }: { signal?: AbortSignal }) =>
  (await api.get<CurrentUser | undefined>('/session', { signal })) ?? null;

/**
 * Asks the platform who is signed in; 204 means guest. Runs once at start, also after the browser comes back from
 * Keycloak (sign-in or sign-out, ADR 0019): a sign-out that left the page shows I-01 here.
 */
export function useSessionBootstrap() {
  const setUser = useSessionStore((s) => s.setUser);
  const setGuest = useSessionStore((s) => s.setGuest);
  const query = useQuery({
    queryKey: sessionKey,
    queryFn: fetchSession,
    retry: false,
    staleTime: Infinity,
    meta: { handlesErrors: true },
  });
  useEffect(() => {
    if (query.data) {
      setUser(query.data);
      return;
    }
    if (query.data !== null && !query.isError) return;
    const notice = takeSignedOutMark() ? 'signed-out' : null;
    // Effects may run twice (StrictMode); the second run must not clear the notice of the first.
    if (notice || useSessionStore.getState().status !== 'guest') setGuest(notice);
  }, [query.data, query.isError, setUser, setGuest]);
  return query;
}

/**
 * Asks the platform again who is signed in, e.g. after the demo stand-in for Keycloak opened a session without
 * leaving the page. Clears all cached data of the previous user first.
 */
export function useRefreshSession() {
  const client = useQueryClient();
  const setUser = useSessionStore((s) => s.setUser);
  const setGuest = useSessionStore((s) => s.setGuest);
  return useCallback(async () => {
    client.clear();
    const user = await client.query({ queryKey: sessionKey, queryFn: fetchSession, staleTime: 0 });
    if (user) setUser(user);
    else setGuest();
    return user;
  }, [client, setUser, setGuest]);
}

/**
 * Sign-out (ADR 0019): the server gateway submits POST /logout and the page leaves (I-01 after the reload); the
 * demo gateway ends the mock session and the sign-in page shows I-01 at once.
 */
export function useSignOut() {
  const setGuest = useSessionStore((s) => s.setGuest);
  const client = useQueryClient();
  return useMutation({
    mutationFn: () => {
      identityGateway().signOut();
      return Promise.resolve();
    },
    onSettled: () => {
      client.clear();
      setGuest('signed-out');
    },
  });
}
