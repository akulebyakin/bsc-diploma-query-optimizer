import type { PlannedFix } from '@/shared/api';
import { InfoTip } from '@/shared/ui';
import { endpointQueries, round } from './model';
import styles from './FixPlanPage.module.css';

/** Queries of one request, before the plan and with the changed code: measured in the application, never estimated. */
export function EndpointCard({ fixes }: { fixes: readonly PlannedFix[] }) {
  const rows = endpointQueries(fixes);
  if (rows.length === 0) return null;
  const changed = rows.some((r) => r.after != null);
  const max = Math.max(1, ...rows.flatMap((r) => [r.before, r.after ?? 0]));
  const bar = (label: string, value: number, className?: string) => (
    <div className={styles.bar}>
      <dt>{label}</dt>
      <dd>
        <span className={styles.track} aria-hidden="true">
          <span className={className} style={{ width: `${(value / max) * 100}%` }} />
        </span>
        <b>{round(value)}</b>
      </dd>
    </div>
  );
  return (
    <section className={styles.card} aria-label="Queries per request">
      <h2>
        Queries per request
        <InfoTip>Measured in the recorded requests of your application.</InfoTip>
      </h2>
      {rows.map((r) => (
        <div key={r.endpoint} className={styles.endpoint}>
          <code>{r.endpoint}</code>
          <dl>
            {bar(changed ? 'Before' : 'Now', r.before)}
            {r.after != null ? bar('After', r.after, styles.after) : null}
          </dl>
        </div>
      ))}
    </section>
  );
}
