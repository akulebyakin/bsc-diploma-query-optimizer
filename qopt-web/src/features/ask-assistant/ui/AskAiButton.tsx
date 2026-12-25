import { forwardRef } from 'react';
import { cx } from '@/shared/lib/cx';
import { Icon } from '@/shared/ui';
import { A } from '../model/messages';
import ai from './ai.module.css';

interface Props {
  onClick: () => void;
  /** Full width, for the bar at the bottom of a phone screen. */
  block?: boolean;
}

/**
 * "Ask AI" (ADR 0083): opens the assistant beside a description. The page shows it only while the assistant is
 * available (useAssistantAvailable) and closed, and returns focus to it when the assistant closes.
 */
export const AskAiButton = forwardRef<HTMLButtonElement, Props>(function AskAiButton(
  { onClick, block = false },
  ref,
) {
  return (
    <button ref={ref} type="button" className={cx(ai.ask, block && ai.askBlock)} onClick={onClick}>
      <Icon name="sparkles" size={20} />
      {A.ASK}
    </button>
  );
});
