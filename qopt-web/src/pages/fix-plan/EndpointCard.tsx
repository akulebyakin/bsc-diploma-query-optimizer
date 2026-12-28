import type { PlannedFix } from '@/shared/api';
import { InfoTip } from '@/shared/ui';
import { count, endpointQueries, round } from './model';
import styles from './FixPlanPage.module.css';

interface Row {
  key: string;
  endpoint: string;
  what: string;
  before: number;
  after: number | null;
  max: number;
  unit: string;
  requests: number;
}

/**
 * What the fixes change in the requests of the application: the time of the query for an index, which leaves the
 * number of queries as it is, and the queries of one request for every other fix. Measured, never estimated.
 */
export function EndpointCard({ fixes }: { fixes: readonly PlannedFix[] }) {
  const index = fixes.filter((f) => f.suggestion?.kind === 'CREATE_INDEX');
  const others = fixes.filter((f) => !index.includes(f));
  const queries = endpointQueries(others);
  const maxQueries = Math.max(1, ...queries.flatMap((r) => [r.before, r.after ?? 0]));
  const rows: Row[] = [
    ...index.flatMap((f) =>
      f.endpoint && f.before?.problemQueryMs != null
        ? [
            {
              key: `time-${f.id}`,
              endpoint: f.endpoint,
              what: 'Query time, median',
              before: f.before.problemQueryMs,
              after: f.after?.problemQueryMs ?? null,
              max: Math.max(f.before.problemQueryMs, f.after?.problemQueryMs ?? 0),
              unit: ' ms',
              requests: f.after?.requests ?? 0,
            },
          ]
        : [],
    ),
    ...queries.map((r) => ({
      ...r,
      key: r.endpoint,
      what: 'Queries per request',
      max: maxQueries,
      unit: '',
      requests: Math.max(
        0,
        ...others.filter((f) => f.endpoint === r.endpoint).map((f) => f.after?.requests ?? 0),
      ),
    })),
  ];
  if (rows.length === 0) return null;
  const bar = (row: Row, label: string, value: number, className?: string) => (
    <div className={styles.bar}>
      <dt>{label}</dt>
      <dd>
        <span className={styles.track} aria-hidden="true">
          <span className={className} style={{ width: `${(value / row.max) * 100}%` }} />
        </span>
        <b>
          {round(value)}
          {row.unit}
        </b>
      </dd>
    </div>
  );
  return (
    <section className={styles.card} aria-label="Before and after">
      <h2>
        Before and after
        <InfoTip>Measured in the recorded requests of your application.</InfoTip>
      </h2>
      {rows.map((r) => (
        <div key={r.key} className={styles.endpoint}>
          <code>{r.endpoint}</code>
          <span className={styles.note}>{r.what}</span>
          <dl>
            {bar(r, r.after == null ? 'Now' : 'Before', r.before)}
            {r.after == null ? null : bar(r, 'After', r.after, styles.after)}
          </dl>
          {r.after == null ? null : (
            <span className={styles.note}>{`After: ${count(r.requests, 'request', 'requests')} so far`}</span>
          )}
        </div>
      ))}
    </section>
  );
}
