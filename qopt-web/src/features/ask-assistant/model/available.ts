import { can, useCurrentUser } from '@/entities/session';
import { env } from '@/shared/config/env';
import { useAssistantInfo } from '../api/assistant';

/**
 * Whether the assistant can be offered to the current user: the role may ask it and the server has it on (GET
 * /assistant answers 200; while it is off the server answers 404 and nothing is rendered). The static demo has no
 * server: there the entry points are shown so that the panel can say the assistant is unavailable; no answer is
 * invented.
 */
export function useAssistantAvailable() {
  const user = useCurrentUser();
  const allowed = can(user, 'askAssistant');
  const info = useAssistantInfo(allowed);
  return {
    available: allowed && (Boolean(info.data) || env.useMockApi),
    maxLength: info.data?.maxMessageLength ?? 2000,
  };
}
