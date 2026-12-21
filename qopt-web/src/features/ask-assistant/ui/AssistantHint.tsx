import { useState } from 'react';
import { Button, Icon, IconButton, InfoTip } from '@/shared/ui';
import { A } from '../model/messages';
import { useAssistantAvailable } from '../model/available';
import ai from './ai.module.css';

const KEY = 'qopt.assistantHint.hidden';

function hiddenBefore(): boolean {
  try {
    return localStorage.getItem(KEY) === '1';
  } catch {
    return false;
  }
}

function rememberHidden(): void {
  try {
    localStorage.setItem(KEY, '1');
  } catch {
    // storage blocked: the hint comes back on the next visit
  }
}

/**
 * The hint on the Problems page that the project has an AI assistant (ADR 0051). Shown while the assistant is
 * available and until the user hides it in this browser; "Explain the top problem" opens the first problem of the
 * list with the chat started.
 */
export function AssistantHint({ onExplainTop }: { onExplainTop?: () => void }) {
  const { available } = useAssistantAvailable();
  const [hidden, setHidden] = useState(hiddenBefore);
  if (!available || hidden) return null;
  return (
    <section className={ai.hint} aria-labelledby="assistant-hint-title">
      <span className={ai.badge}>
        <Icon name="sparkles" size={20} />
      </span>
      <div className={ai.hintText}>
        <p className={ai.hintTitle} id="assistant-hint-title">
          <span className={ai.text}>{A.TITLE}</span> {A.HINT_TITLE}
        </p>
        <InfoTip label="About the AI assistant">{A.HINT}</InfoTip>
      </div>
      <div className={ai.hintActions}>
        {onExplainTop ? (
          <Button variant="primary" icon="sparkles" className={ai.fill} onClick={onExplainTop}>
            {A.EXPLAIN_TOP}
          </Button>
        ) : null}
        <IconButton
          icon="x"
          label={A.HIDE_HINT}
          onClick={() => {
            rememberHidden();
            setHidden(true);
          }}
        />
      </div>
    </section>
  );
}
