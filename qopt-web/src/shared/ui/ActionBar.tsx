import type { ReactNode } from 'react';
import { cx } from '@/shared/lib/cx';
import styles from './ActionBar.module.css';

/**
 * Buttons that finish a form (ADR 0014). On phones the bar sticks to the bottom third of the screen, within thumb
 * reach, above the tab bar and above the on-screen keyboard (--keyboard-inset), so Submit is never covered.
 */
export function ActionBar({ children, className }: { children: ReactNode; className?: string }) {
  return (
    <div className={cx(styles.bar, className)} data-action="">
      {children}
    </div>
  );
}
