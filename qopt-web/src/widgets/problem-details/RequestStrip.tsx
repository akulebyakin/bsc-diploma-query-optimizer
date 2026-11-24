import { memo } from 'react';
import { cx } from '@/shared/lib/cx';
import { describeRanges } from '@/shared/lib/format';
import styles from './ProblemDetails.module.css';

/** Queries of one request in order; repeated ones filled with a pattern, so colour is not the only cue (SCR-06). */
export const RequestStrip = memo(function RequestStrip({ sequence }: { sequence: boolean[] }) {
  const repeated = sequence.filter(Boolean).length;
  const alt = `${sequence.length} queries; queries ${describeRanges(sequence)} are the same repeated query`;
  return (
    <figure className={styles.strip}>
      <figcaption className={styles.caption}>Queries of one request, in order</figcaption>
      <div className={styles.squares} role="img" aria-label={alt}>
        {sequence.map((r, i) => (
          <span key={i} className={cx(styles.square, r && styles.repeated)} />
        ))}
      </div>
      <div className={styles.legend} aria-hidden="true">
        <span>
          <span className={cx(styles.square, styles.repeated)} /> Repeated query ({repeated})
        </span>
        <span>
          <span className={styles.square} /> Other ({sequence.length - repeated})
        </span>
      </div>
    </figure>
  );
});
