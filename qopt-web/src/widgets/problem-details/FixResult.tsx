import { VerdictChip } from '@/entities/suggestion';
import type { SuggestionSummary } from '@/shared/api';
import { Icon } from '@/shared/ui';
import styles from './ProblemDetails.module.css';

/** What the test of a fix showed, or that there was none: "✓ 4.6× faster", the verdict, "Not tested yet". */
export function FixResult({ fix }: { fix: Pick<SuggestionSummary, 'verdict' | 'speedup'> }) {
  if (!fix.verdict) return <span className={styles.untested}>Not tested yet</span>;
  if (fix.verdict !== 'IMPROVES' || !fix.speedup) return <VerdictChip verdict={fix.verdict} />;
  return (
    <span className={styles.faster}>
      <Icon name="check" />
      {`${fix.speedup.toFixed(fix.speedup < 1.1 ? 2 : 1)}× faster`}
    </span>
  );
}
