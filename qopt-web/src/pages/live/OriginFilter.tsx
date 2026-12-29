import type { QueryOrigin } from '@/shared/api';
import { ORIGINS, originValues } from './origins';
import styles from './Monitor.module.css';

/** "All, HTTP, Kafka, ...": one choice for the dots, the figures and the list below. */
export function OriginFilter({
  value,
  present,
  onChange,
}: {
  value: QueryOrigin | null;
  /** Origins with queries in the period; the chosen one stays although it has none. */
  present: readonly QueryOrigin[];
  onChange: (origin: QueryOrigin | null) => void;
}) {
  const shown = originValues.filter((o) => present.includes(o) || o === value);
  return (
    <fieldset className={styles.origins}>
      <legend className="visually-hidden">Type</legend>
      {[null, ...shown].map((o) => (
        <label key={o ?? 'ALL'} className={styles.origin}>
          <input
            type="radio"
            name="live-origin"
            className="visually-hidden"
            checked={o === value}
            onChange={() => onChange(o)}
          />
          {o ? <i className={styles.dot} style={{ background: ORIGINS[o].color }} /> : null}
          {o ? ORIGINS[o].label : 'All'}
        </label>
      ))}
    </fieldset>
  );
}
