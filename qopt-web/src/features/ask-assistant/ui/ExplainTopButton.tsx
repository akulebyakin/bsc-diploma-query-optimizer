import { Button } from '@/shared/ui';
import { A } from '../model/messages';
import { useAssistantAvailable } from '../model/available';
import ai from './ai.module.css';

/**
 * "Explain the top problem" on the Problems page (ADR 0061, replaces the hint banner of ADR 0051): a pill in the
 * assistant's colours at the end of the filter row, shown while the assistant is available.
 */
export function ExplainTopButton({ onExplainTop }: { onExplainTop?: () => void }) {
  const { available } = useAssistantAvailable();
  if (!available || !onExplainTop) return null;
  return (
    <Button
      variant="primary"
      icon="sparkles"
      className={`${ai.fill} ${ai.pill}`}
      onClick={onExplainTop}
      title={A.EXPLAIN_TOP}
    >
      {A.EXPLAIN_TOP}
    </Button>
  );
}
