import type { ReactNode } from 'react';
import { InfoTip } from '@/shared/ui';
import styles from './FixPlanPage.module.css';

interface StepProps {
  title: string;
  info?: string;
  action?: ReactNode;
  children?: ReactNode;
}

/** One card with the next thing to do. */
export function Step({ title, info, action, children }: StepProps) {
  return (
    <section className={styles.next} aria-label={title}>
      <div className={styles.nextHead}>
        <h2>
          {title}
          {info ? <InfoTip>{info}</InfoTip> : null}
        </h2>
        {action}
      </div>
      {children}
    </section>
  );
}
