import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useEffect } from 'react';
import { api, type CurrentUser, type SignInRequest } from '@/shared/api';
import { useSessionStore } from '../model/store';

export const sessionKey = ['session'] as const;

/** Asks the platform who is signed in; 401 means guest. Runs once at start. */
export function useSessionBootstrap() {
  const setUser = useSessionStore((s) => s.setUser);
  const setGuest = useSessionStore((s) => s.setGuest);
  const query = useQuery({
    queryKey: sessionKey,
    // 200 = signed in, 204 = guest (undefined); null keeps the query defined for TanStack Query.
    queryFn: async ({ signal }) => (await api.get<CurrentUser | undefined>('/session', { signal })) ?? null,
    retry: false,
    staleTime: Infinity,
    meta: { handlesErrors: true },
  });
  useEffect(() => {
    if (query.data) setUser(query.data);
    else if (query.data === null || query.isError) setGuest();
  }, [query.data, query.isError, setUser, setGuest]);
  return query;
}

export function useSignIn() {
  const setUser = useSessionStore((s) => s.setUser);
  const client = useQueryClient();
  return useMutation({
    mutationFn: (body: SignInRequest) => api.post<CurrentUser>('/session', body),
    meta: { handlesErrors: true },
    onSuccess: (user) => {
      client.clear();
      client.setQueryData(sessionKey, user);
      setUser(user);
    },
  });
}

export function useSignOut() {
  const setGuest = useSessionStore((s) => s.setGuest);
  const client = useQueryClient();
  return useMutation({
    mutationFn: () => api.delete('/session'),
    onSettled: () => {
      client.clear();
      setGuest('signed-out');
    },
  });
}
