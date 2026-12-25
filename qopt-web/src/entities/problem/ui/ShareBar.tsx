import { formatShare } from '@/shared/lib/format';
import { Meter, toneColor } from '@/shared/ui';
import type { ProblemType } from '@/shared/api/types';
import { problemTypes } from '../model/labels';
import styles from './ShareBar.module.css';

/** Share of time as a bar in the type's colour plus the number: the number carries the value (D6, ADR 0061). */
export function ShareBar({
  share,
  type,
  compact = false,
}: {
  /** Null = not measured: the check knows no request of the query, so there is no share to show (ADR 0074). */
  share: number | null;
  type: ProblemType;
  compact?: boolean;
}) {
  if (share === null) return <span className={styles.unknown}>Not measured</span>;
  return (
    <span className={styles.wrap}>
      <Meter value={share} color={toneColor(problemTypes[type].tone)} width={compact ? '3.75rem' : '6rem'} />
      <span className={styles.value}>{formatShare(share)}</span>
    </span>
  );
}
