import { useMutation, useQuery } from '@tanstack/react-query';
import {
  api,
  type AssistantConversation,
  type AssistantInfo,
  type AssistantMessage,
  type FeedbackRequest,
  type MessageExchange,
  type SendMessageRequest,
} from '@/shared/api';

/**
 * Settings of the assistant (ADR 0046). The server answers 404 while the assistant is off; the caller hides every
 * trace of it then, so the interceptor must not open the "not found" page (handlesErrors).
 */
export function useAssistantInfo(enabled: boolean) {
  return useQuery({
    queryKey: ['assistant'],
    queryFn: ({ signal }) => api.get<AssistantInfo>('/assistant', { signal }),
    enabled,
    retry: false,
    staleTime: 5 * 60_000,
    meta: { handlesErrors: true },
  });
}

export function useCreateConversation(projectId: number) {
  return useMutation({
    mutationFn: (problemId: number | undefined) =>
      api.post<AssistantConversation>(
        `/projects/${projectId}/assistant/conversations`,
        problemId === undefined ? {} : { problemId },
      ),
    meta: { handlesErrors: true },
  });
}

/** Reads a conversation of the caller to continue it; 404 when it expired or is someone else's. */
export function useOpenConversation() {
  return useMutation({
    mutationFn: (conversationId: string) =>
      api.get<AssistantConversation>(`/assistant/conversations/${conversationId}`),
    meta: { handlesErrors: true },
  });
}

export function useSendMessage() {
  return useMutation({
    mutationFn: ({ conversationId, body }: { conversationId: string; body: SendMessageRequest }) =>
      api.post<MessageExchange>(`/assistant/conversations/${conversationId}/messages`, body),
    meta: { handlesErrors: true },
  });
}

export function useFeedback() {
  return useMutation({
    mutationFn: ({
      conversationId,
      messageId,
      rating,
    }: {
      conversationId: string;
      messageId: string;
      rating: FeedbackRequest['rating'];
    }) =>
      api.put<AssistantMessage>(`/assistant/conversations/${conversationId}/messages/${messageId}/feedback`, {
        rating,
      }),
    meta: { handlesErrors: true },
  });
}
