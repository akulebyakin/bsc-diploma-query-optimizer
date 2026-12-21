import { memo } from 'react';
import { cx } from '@/shared/lib/cx';
import { describeRanges } from '@/shared/lib/format';
import styles from './ProblemDetails.module.css';

/**
 * Queries of one request in order as bars (ADR 0061): the repeated query is a tall bar in the N+1 colour, any other a
 * short grey one, so height and colour both tell them apart.
 */
export const RequestStrip = memo(function RequestStrip({ sequence }: { sequence: boolean[] }) {
  const repeated = sequence.filter(Boolean).length;
  const alt = `${sequence.length} queries; queries ${describeRanges(sequence)} are the same repeated query`;
  return (
    <figure className={styles.strip}>
      <div className={styles.stripHead}>
        <figcaption>One request</figcaption>
        <span className={styles.legend} aria-hidden="true">
          <span>
            <span className={cx(styles.swatch, styles.repeated)} />
            {`repeated ${repeated}`}
          </span>
          <span>
            <span className={styles.swatch} />
            {`other ${sequence.length - repeated}`}
          </span>
        </span>
      </div>
      <div className={styles.bars} role="img" aria-label={alt}>
        {sequence.map((r, i) => (
          <span key={i} className={cx(styles.bar, r && styles.repeated)} />
        ))}
      </div>
    </figure>
  );
});
