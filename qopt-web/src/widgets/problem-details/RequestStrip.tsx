import { memo } from 'react';
import { cx } from '@/shared/lib/cx';
import { describeRanges } from '@/shared/lib/format';
import styles from './ProblemDetails.module.css';

/**
 * Queries of one request in order as bars (ADR 0061): the repeated query is a tall bar in the N+1 colour, any other a
 * short grey one, so height and colour both tell them apart.
 */
export const RequestStrip = memo(function RequestStrip({
  sequence,
  name,
}: {
  sequence: boolean[];
  /** What the coloured bars are, e.g. "same query, visits". */
  name: string;
}) {
  const repeated = sequence.filter(Boolean).length;
  const alt = `${sequence.length} queries; queries ${describeRanges(sequence)} are the same repeated query`;
  return (
    <>
      <div className={styles.bars} role="img" aria-label={alt}>
        {sequence.map((r, i) => (
          <span key={i} className={cx(styles.bar, r && styles.repeated)} />
        ))}
      </div>
      <div className={styles.legend} aria-hidden="true">
        <span>
          <span className={cx(styles.swatch, styles.repeated)} />
          <b>{repeated}</b> {name}
        </span>
        <span>
          <span className={styles.swatch} />
          <b>{sequence.length - repeated}</b> other
        </span>
      </div>
    </>
  );
});
