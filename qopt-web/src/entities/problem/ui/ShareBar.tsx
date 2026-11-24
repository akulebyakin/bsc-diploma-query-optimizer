import { formatShare } from '@/shared/lib/format';
import styles from './ShareBar.module.css';

/** Share of time as a bar plus the number: the bar gives order, the number the value, colour is not needed (D6). */
export function ShareBar({ share }: { share: number }) {
  return (
    <span className={styles.wrap}>
      <span className={styles.track} aria-hidden="true">
        <span className={styles.fill} style={{ width: `${Math.round(share * 100)}%` }} />
      </span>
      <span className={styles.value}>{formatShare(share)}</span>
    </span>
  );
}
