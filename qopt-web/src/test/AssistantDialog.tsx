import { useState } from 'react';
import { AssistantPanel, useAssistantAvailable } from '@/features/ask-assistant';
import type { ProblemType } from '@/shared/api';
import { Button } from '@/shared/ui';

/** Test helper: a button that opens the dialog layout of the assistant about problem 101 of project 1. */
export function AssistantDialog({
  problemType = 'N_PLUS_ONE',
  question,
}: {
  problemType?: ProblemType;
  question?: string;
}) {
  const { available, maxLength } = useAssistantAvailable();
  const [open, setOpen] = useState(false);
  if (!available) return null;
  return (
    <>
      <Button onClick={() => setOpen(true)}>Open the assistant</Button>
      {open ? (
        <AssistantPanel
          open
          onClose={() => setOpen(false)}
          projectId={1}
          problemId={101}
          problemType={problemType}
          question={question}
          maxLength={maxLength}
        />
      ) : null}
    </>
  );
}
