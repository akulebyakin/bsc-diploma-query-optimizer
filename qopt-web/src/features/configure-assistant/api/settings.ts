import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  api,
  type AssistantModelRequest,
  type AssistantModelTestResult,
  type AssistantSettings,
} from '@/shared/api';

/** Slot of a model in a path (ADR 0054). */
export type SlotId = 'primary' | 'fallback';

export const assistantSettingsKey = ['assistant', 'settings'] as const;

/** Models of the assistant as an administrator sees them; the key itself never comes back. */
export function useAssistantSettings() {
  return useQuery({
    queryKey: assistantSettingsKey,
    queryFn: ({ signal }) => api.get<AssistantSettings>('/assistant/settings', { signal }),
    meta: { inlineErrors: true },
  });
}

function useSettingsMutation<V>(call: (v: V) => Promise<AssistantSettings>) {
  const client = useQueryClient();
  return useMutation({
    mutationFn: call,
    meta: { handlesErrors: true },
    onSuccess: (settings) => {
      client.setQueryData(assistantSettingsKey, settings);
      // the chat reads GET /assistant to know whether it is on and which model answers
      void client.invalidateQueries({ queryKey: ['assistant'], exact: true });
    },
  });
}

export function useSaveAssistantModel() {
  return useSettingsMutation(({ slot, body }: { slot: SlotId; body: AssistantModelRequest }) =>
    api.put<AssistantSettings>(`/assistant/settings/${slot}`, body),
  );
}

export function useRemoveAssistantModel() {
  return useSettingsMutation((slot: SlotId) => api.delete<AssistantSettings>(`/assistant/settings/${slot}`));
}

export function useTestAssistantModel() {
  return useMutation({
    mutationFn: ({ slot, body }: { slot: SlotId; body: AssistantModelRequest }) =>
      api.post<AssistantModelTestResult>(`/assistant/settings/${slot}/test`, body),
    meta: { handlesErrors: true },
  });
}
