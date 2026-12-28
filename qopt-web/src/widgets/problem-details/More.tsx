import type { ReactNode } from 'react';
import { Icon } from '@/shared/ui';
import styles from './ProblemDetails.module.css';

/** One closed row under the fix: what it holds and its short answer, the content on a click. */
export function More({ title, brief, children }: { title: string; brief?: ReactNode; children: ReactNode }) {
  return (
    <details className={styles.raw}>
      <summary>
        <Icon name="chevron-right" />
        <span className={styles.moreTitle}>{title}</span>
        {brief ? <span className={styles.moreBrief}>{brief}</span> : null}
      </summary>
      <div className={styles.rawBody}>{children}</div>
    </details>
  );
}
