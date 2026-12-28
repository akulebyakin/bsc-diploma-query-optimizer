import type { ReactNode } from 'react';
import type { QueryChange, QueryLoad, VerificationResult } from '@/shared/api';
import { formatMs, formatQueries } from '@/shared/lib/format';
import { CodeLine, Icon, InfoTip } from '@/shared/ui';
import { PlanComparison } from './PlanComparison';
import styles from './WholeRequest.module.css';

type Side = 'before' | 'after';

/** What a query does in the replay; the contract names its part (`QueryChange.label`). */
const NAMES: Record<string, string> = {
  parent: 'First query',
  child: 'Repeated query',
  batch: 'One query for all',
  insert: 'One row at a time',
  'insert batch': 'All rows at once',
  'statement 1': 'Query',
};
const nameOf = (label: string) => NAMES[label] ?? label.replace(/^statement/, 'Query');

function sum(queries: QueryChange[], side: Side): QueryLoad {
  return queries.reduce(
    (total, q) => ({ runs: total.runs + (q[side]?.runs ?? 0), ms: total.ms + (q[side]?.ms ?? 0) }),
    { runs: 0, ms: 0 },
  );
}

/**
 * One replayed request before and after as a whole (ADR 0108): a batch query next to one of the 14 small ones it
 * replaces would look worse. The bars share one scale and take the colour of the verdict, so a slower fix looks slower.
 */
export function WholeRequest({ result: r }: { result: VerificationResult }) {
  // results stored before the queries were measured have only their plans
  if (r.queries.length === 0) return <PlanComparison pairs={r.plans} />;

  const total = { before: sum(r.queries, 'before'), after: sum(r.queries, 'after') };
  const max = Math.max(total.before.ms, total.after.ms) || 1;
  const tone = r.verdict === 'IMPROVES' ? 'good' : r.verdict === 'DEGRADES' ? 'bad' : undefined;
  const cell = (side: Side, load: QueryLoad | null | undefined): ReactNode => (
    <span role="cell" className={styles.side} data-label={side === 'before' ? 'Before' : 'After'}>
      {load ? (
        <>
          <span className={styles.runs}>{formatQueries(load.runs)}×</span>
          <span className={styles.track}>
            <i
              data-tone={side === 'after' ? tone : undefined}
              style={{ width: `${(load.ms / max) * 100}%` }}
            />
          </span>
          <b>{formatMs(load.ms)}</b>
        </>
      ) : (
        <span className={styles.none}>–</span>
      )}
    </span>
  );

  return (
    <div className={styles.wrap}>
      <div className={styles.table} role="table" aria-label="Queries of one request before and after">
        <div role="row" className={styles.head}>
          <span role="columnheader" className={styles.title}>
            Queries of one request
            <InfoTip>
              How often each replayed query runs and its part of the typical request (median). Other queries
              of the page are not replayed.
            </InfoTip>
          </span>
          <span role="columnheader">Before</span>
          <span role="columnheader">After</span>
        </div>
        {r.queries.map((q) => (
          <div role="row" key={`${q.label} ${q.sql}`}>
            <span role="cell">
              {nameOf(q.label)}
              <CodeLine code={q.sql} copyLabel={`Copy the query: ${nameOf(q.label)}`} />
            </span>
            {cell('before', q.before)}
            {cell('after', q.after)}
          </div>
        ))}
        <div role="row" className={styles.total}>
          <span role="cell">Total</span>
          {cell('before', total.before)}
          {cell('after', total.after)}
        </div>
      </div>
      {r.plans.length > 0 ? (
        <details className={styles.plans}>
          <summary>
            <Icon name="chevron-right" />
            PostgreSQL plans
          </summary>
          <PlanComparison pairs={r.plans} />
        </details>
      ) : null}
    </div>
  );
}
