import { useState } from 'react';
import { can, useCurrentUser } from '@/entities/session';
import type { ProblemType } from '@/shared/api';
import { env } from '@/shared/config/env';
import { Button } from '@/shared/ui';
import { useAssistantInfo } from '../api/assistant';
import { A } from '../model/messages';
import { AssistantPanel } from './AssistantPanel';

interface Props {
  projectId: number;
  problemId: number;
  problemType: ProblemType;
}

/**
 * "Explain with AI assistant" on the problem screen (ADR 0046). Shown only when the server says the assistant is on
 * (GET /assistant answers 200); while it is off the server answers 404 and nothing is rendered. The static demo has
 * no server: there the button opens a panel whose first call fails with 503 and which then says the assistant is
 * unavailable in the static demo; no answer is invented.
 */
export function AskAssistantButton({ projectId, problemId, problemType }: Props) {
  const user = useCurrentUser();
  const allowed = can(user, 'askAssistant');
  const info = useAssistantInfo(allowed);
  const [open, setOpen] = useState(false);
  // The static demo (mock API) shows the button so that the panel can say the assistant is unavailable there.
  if (!allowed || (!info.data && !env.useMockApi)) return null;
  return (
    <>
      <Button icon="lightbulb" onClick={() => setOpen(true)}>
        {A.BUTTON}
      </Button>
      {open ? (
        <AssistantPanel
          open
          onClose={() => setOpen(false)}
          projectId={projectId}
          problemId={problemId}
          problemType={problemType}
          maxLength={info.data?.maxMessageLength ?? 2000}
        />
      ) : null}
    </>
  );
}
