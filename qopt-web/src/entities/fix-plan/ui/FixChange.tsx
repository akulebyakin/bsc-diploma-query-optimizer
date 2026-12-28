import type { Suggestion } from '@/shared/api';
import { CodeLine } from '@/shared/ui';
import { Advice } from './Advice';

/** The change of a fix: a line of code to copy, or for an advice its words with the code in blocks. */
export function FixChange({
  title,
  change,
  kind,
}: {
  title: string;
  change: string;
  /** None for a problem that has only advice. */
  kind?: Suggestion['kind'];
}) {
  return !kind || kind === 'BATCH_WRITE' ? (
    // the title already says the first words
    <Advice text={change.startsWith(`${title}: `) ? change.slice(title.length + 2) : change} />
  ) : (
    <CodeLine code={change} copyLabel={`Copy the fix: ${title}`} />
  );
}
