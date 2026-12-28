import { CodeLine } from '@/shared/ui';
import { adviceParts, type AdvicePart } from '../model/advice';
import styles from './Advice.module.css';

/** What to change by hand: words as text, code in blocks with "Copy" (ADR 0110). */
export function Advice({ text }: { text: string }) {
  // words and names between two blocks are one paragraph
  const lines: AdvicePart[][] = [];
  for (const part of adviceParts(text)) {
    const last = lines.at(-1);
    if (part.kind === 'code' || !last || last[0]?.kind === 'code') lines.push([part]);
    else last.push(part);
  }
  return (
    <div className={styles.advice}>
      {lines.map((line, i) =>
        line[0]?.kind === 'code' ? (
          <CodeLine key={i} code={line[0].value} copyLabel={`Copy ${line[0].value}`} />
        ) : (
          <p key={i}>
            {line.map((part, k) =>
              part.kind === 'name' ? <code key={k}>{part.value}</code> : <span key={k}>{part.value}</span>,
            )}
          </p>
        ),
      )}
    </div>
  );
}
