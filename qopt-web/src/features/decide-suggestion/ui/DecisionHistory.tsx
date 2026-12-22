import type { Suggestion } from '@/shared/api';
import { formatDateTime } from '@/shared/lib/format';
import styles from './DecisionHistory.module.css';

const verbs: Record<string, string> = {
  UNVERIFIED: 'Created',
  VERIFIED: 'Tested',
  ACCEPTED: 'Accepted',
  REJECTED: 'Rejected',
};

/** Who created, tested and decided the suggestion, newest first, with the reasons quoted (SC3). */
export function DecisionHistory({ history }: { history: Suggestion['history'] }) {
  return (
    <ol className={styles.history} aria-label="History">
      {[...history].reverse().map((h, i) => (
        <li key={`${h.changedAt}-${i}`}>
          <span>
            {verbs[h.newStatus] ?? h.newStatus} by {h.changedBy ?? 'the platform'},{' '}
            {formatDateTime(h.changedAt)}
          </span>
          {h.reason ? <q className={styles.reason}>{h.reason}</q> : null}
        </li>
      ))}
    </ol>
  );
}
