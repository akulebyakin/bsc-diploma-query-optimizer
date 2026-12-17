import { useState } from 'react';
import type { ProblemType } from '@/shared/api';
import { Button } from '@/shared/ui';
import { useAssistantAvailable } from '../model/available';
import { A } from '../model/messages';
import { AssistantPanel } from './AssistantPanel';
import ai from './ai.module.css';

interface Props {
  projectId: number;
  problemId: number;
  problemType: ProblemType;
  /**
   * Opens the chat in place (the detail pane, ADR 0051) with the prepared question, or with one of the offered
   * questions. Without it the chat opens as a dialog.
   */
  onOpen?: (question?: string) => void;
  /** Opens the dialog at once, e.g. after "Explain the top problem" on a narrow screen. */
  autoOpen?: boolean;
}

/**
 * "Explain with AI assistant" on the problem screen (ADR 0046, ADR 0051): a gradient button and three follow-up
 * questions under it, so the assistant is seen before it is used.
 */
export function AskAssistantButton({ projectId, problemId, problemType, onOpen, autoOpen = false }: Props) {
  const { available, maxLength } = useAssistantAvailable();
  const [dialog, setDialog] = useState<{ question?: string } | null>(autoOpen ? {} : null);
  if (!available) return null;
  const open = (question?: string) => (onOpen ? onOpen(question) : setDialog({ question }));
  return (
    <>
      <div className={ai.cta}>
        <Button
          variant="primary"
          size="large"
          block
          icon="sparkles"
          className={ai.fill}
          onClick={() => open()}
        >
          {A.BUTTON}
        </Button>
        <div className={ai.prompts} role="group" aria-label={A.PROMPTS_LABEL}>
          {A.PROMPTS.map((question) => (
            <button key={question} type="button" className={ai.prompt} onClick={() => open(question)}>
              {question}
            </button>
          ))}
        </div>
      </div>
      {dialog ? (
        <AssistantPanel
          open
          onClose={() => setDialog(null)}
          projectId={projectId}
          problemId={problemId}
          problemType={problemType}
          question={dialog.question}
          maxLength={maxLength}
        />
      ) : null}
    </>
  );
}
