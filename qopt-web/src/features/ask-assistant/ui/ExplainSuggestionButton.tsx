import { useState } from 'react';
import { Icon } from '@/shared/ui';
import { useAssistantAvailable } from '../model/available';
import { A } from '../model/messages';
import { AssistantPanel } from './AssistantPanel';
import ai from './ai.module.css';

interface Props {
  projectId: number;
  problemId: number;
  suggestionId: number;
  /** Title of the suggestion: names the button where several are on the page. */
  title: string;
  /** Opens the chat elsewhere (the detail pane); without it the chat opens as a dialog. */
  onOpen?: () => void;
}

/** "Explain" at a suggestion (ADR 0068): what the fix changes, why it helps and what it can cost. */
export function ExplainSuggestionButton({ projectId, problemId, suggestionId, title, onOpen }: Props) {
  const { available, maxLength } = useAssistantAvailable();
  const [dialog, setDialog] = useState(false);
  if (!available) return null;
  return (
    <>
      <button
        type="button"
        className={`${ai.prompt} ${ai.explain}`}
        aria-label={`${A.EXPLAIN_SUGGESTION} suggestion: ${title}`}
        onClick={onOpen ?? (() => setDialog(true))}
      >
        <Icon name="sparkles" />
        {A.EXPLAIN_SUGGESTION}
      </button>
      {dialog ? (
        <AssistantPanel
          open
          onClose={() => setDialog(false)}
          projectId={projectId}
          problemId={problemId}
          suggestionId={suggestionId}
          maxLength={maxLength}
        />
      ) : null}
    </>
  );
}
