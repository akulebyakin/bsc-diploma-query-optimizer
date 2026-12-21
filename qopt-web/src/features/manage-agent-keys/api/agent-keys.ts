import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { api, type AgentKey, type CreateAgentKeyRequest, type CreatedAgentKey } from '@/shared/api';

export const agentKeysKey = ['profile', 'agent-keys'] as const;

/** The own keys of AI agents for the MCP endpoint (listAgentKeys, ADR 0063). */
export function useAgentKeys() {
  return useQuery({
    queryKey: agentKeysKey,
    queryFn: ({ signal }) => api.get<AgentKey[]>('/profile/agent-keys', { signal }),
    meta: { inlineErrors: true },
  });
}

/** Creates a key (createAgentKey); the key itself is in this answer only and never cached. */
export function useCreateAgentKey() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (body: CreateAgentKeyRequest) => api.post<CreatedAgentKey>('/profile/agent-keys', body),
    meta: { handlesErrors: true },
    onSuccess: () => void client.invalidateQueries({ queryKey: agentKeysKey }),
  });
}

/** Revokes one of the own keys at once (revokeAgentKey). */
export function useRevokeAgentKey() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (id: number) => api.delete<AgentKey>(`/profile/agent-keys/${id}`),
    onSuccess: () => void client.invalidateQueries({ queryKey: agentKeysKey }),
  });
}
