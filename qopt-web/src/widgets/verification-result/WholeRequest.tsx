import type { ReactNode } from 'react';
import type { VerificationResult } from '@/shared/api';
import { formatMs } from '@/shared/lib/format';
import { CodeLine, Icon } from '@/shared/ui';
import { PlanComparison } from './PlanComparison';
import styles from './WholeRequest.module.css';

interface Side {
  runs: number;
  ms: number;
}
interface Line {
  name: string;
  sql?: string;
  before: Side | null;
  after: Side | null;
}

/** PROTOTYPE numbers: the platform would count every query of the replayed request, before and after. */
const LINES: Line[] = [
  {
    name: 'Visits of one pet',
    sql: 'select … from visits where pet_id = ?',
    before: { runs: 14, ms: 12.6 },
    after: null,
  },
  {
    name: 'Visits of all pets at once',
    sql: 'select … from visits where pet_id = any (?)',
    before: null,
    after: { runs: 1, ms: 1.5 },
  },
  { name: '7 other queries, not changed', before: { runs: 7, ms: 1.6 }, after: { runs: 7, ms: 1.6 } },
];

/** One request before and after as a whole: a batch query next to one of 14 small ones would look worse. */
export function WholeRequest({ result: r }: { result: VerificationResult }) {
  const total = (side: 'before' | 'after') =>
    LINES.reduce((n, l) => ({ runs: n.runs + (l[side]?.runs ?? 0), ms: n.ms + (l[side]?.ms ?? 0) }), { runs: 0, ms: 0 });
  const max = total('before').ms;
  const cell = (s: Side | null, tone?: 'good'): ReactNode =>
    s ? (
      <>
        <span className={styles.runs}>{s.runs === 1 ? 'once' : `${s.runs} times`}</span>
        <span className={styles.track}>
          <i data-tone={tone} style={{ width: `${(s.ms / max) * 100}%` }} />
        </span>
        <b>{formatMs(s.ms)}</b>
      </>
    ) : (
      <span className={styles.none}>not run</span>
    );
  return (
    <div className={styles.wrap}>
      <div className={styles.table} role="table" aria-label="Queries of one request before and after">
        <div role="row" className={styles.head}>
          <span role="columnheader">Queries of one request</span>
          <span role="columnheader">Before</span>
          <span role="columnheader">After</span>
        </div>
        {LINES.map((l) => (
          <div role="row" key={l.name} className={l.sql ? undefined : styles.same}>
            <span role="cell">
              {l.name}
              {l.sql ? <CodeLine code={l.sql} copyLabel={`Copy the query: ${l.name}`} /> : null}
            </span>
            <span role="cell" className={styles.side} data-label="Before">
              {cell(l.before)}
            </span>
            <span role="cell" className={styles.side} data-label="After">
              {cell(l.after, 'good')}
            </span>
          </div>
        ))}
        <div role="row" className={styles.total}>
          <span role="cell">Whole request</span>
          <span role="cell" className={styles.side} data-label="Before">
            {cell(total('before'))}
          </span>
          <span role="cell" className={styles.side} data-label="After">
            {cell(total('after'), 'good')}
          </span>
        </div>
      </div>
      <details className={styles.plans}>
        <summary>
          <Icon name="chevron-right" />
          PostgreSQL plans (EXPLAIN ANALYZE)
        </summary>
        <PlanComparison pairs={r.plans} />
      </details>
    </div>
  );
}
