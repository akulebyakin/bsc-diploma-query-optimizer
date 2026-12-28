import { useState } from 'react';
import type { ProblemDetail } from '@/shared/api';
import { formatDate } from '@/shared/lib/format';
import { Button, CodeLine, ConfirmDialog, Icon } from '@/shared/ui';
import styles from './FixChooser.module.css';

interface Fixed {
  before: string;
  after: string;
  unit: string;
  fix: string;
  code?: string;
  pr: number | null;
  by?: string;
  at: string;
}

export const fixedOf = (id: number) =>
  (JSON.parse(localStorage.getItem('mockup.fixed') ?? '{}') as Record<number, Fixed | undefined>)[id];

/** PROTOTYPE: a fixed problem says what helped, by how much, who changed the code, and has a way back. */
export function FixedCard({ problem: p, fixed: f, level }: { problem: ProblemDetail; fixed: Fixed; level: 2 | 3 }) {
  const [asking, setAsking] = useState(false);
  const Heading = level === 2 ? 'h2' : 'h3';
  return (
    <section className={styles.block}>
      <div className={styles.fixed}>
        <Heading>
          <Icon name="circle-check" />
          Fixed
        </Heading>
        <p className={styles.big}>
          <s>{f.before}</s> <span aria-hidden="true">→</span> <b>{f.after}</b> <span>{f.unit}</span>
        </p>
        <dl>
          <dt>Fix</dt>
          <dd>
            {f.fix}
            {f.code ? <CodeLine code={f.code} copyLabel={`Copy the fix: ${f.fix}`} /> : null}
          </dd>
          <dt>Changed by</dt>
          <dd>
            {f.pr ? (
              <a href={`https://github.com/x/pull/${f.pr}`} target="_blank" rel="noreferrer">
                Pull request #{f.pr} <Icon name="external-link" />
              </a>
            ) : (
              (f.by ?? 'By hand')
            )}
          </dd>
          <dt>Works live since</dt>
          <dd>{formatDate(f.at)}</dd>
        </dl>
        <div>
          <Button onClick={() => setAsking(true)}>Back to the plan</Button>
        </div>
      </div>
      <ConfirmDialog
        open={asking}
        title="Back to the plan?"
        text={`"${p.title}" returns to step 3, Change the code. Your code and the pull request do not change.`}
        confirmLabel="Back to the plan"
        cancelLabel="Keep as fixed"
        onCancel={() => setAsking(false)}
        onConfirm={() => setAsking(false)}
      />
    </section>
  );
}
