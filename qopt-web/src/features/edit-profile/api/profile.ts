import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { sessionKey, useSessionStore } from '@/entities/session';
import { userKeys } from '@/entities/user';
import { api, type CurrentUser, type Profile, type ProfileUpdate } from '@/shared/api';

export const profileKey = ['profile'] as const;

/** The own account with name and e-mail in clear (getProfile, ADR 0056). */
export function useProfile() {
  return useQuery({
    queryKey: profileKey,
    queryFn: ({ signal }) => api.get<Profile>('/profile', { signal }),
    meta: { inlineErrors: true },
  });
}

/**
 * Changes the own full name (updateProfile). The account menu shows the masked name of GET /session, so the session
 * is asked again afterwards; the administration list shows the own row in clear, so it is refreshed too.
 */
export function useUpdateProfile() {
  const client = useQueryClient();
  const setUser = useSessionStore((s) => s.setUser);
  return useMutation({
    mutationFn: (body: ProfileUpdate) => api.patch<Profile>('/profile', body),
    meta: { handlesErrors: true },
    onSuccess: async (profile) => {
      client.setQueryData(profileKey, profile);
      void client.invalidateQueries({ queryKey: userKeys.all });
      const user = await client.query({
        queryKey: sessionKey,
        queryFn: async ({ signal }) =>
          (await api.get<CurrentUser | undefined>('/session', { signal })) ?? null,
        staleTime: 0,
      });
      if (user) setUser(user);
    },
  });
}
