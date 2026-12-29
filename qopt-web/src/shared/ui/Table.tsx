import type { ReactNode } from 'react';
import { cx } from '@/shared/lib/cx';
import { InfoTip } from './InfoTip';
import { Icon } from './Icon';
import styles from './Table.module.css';

export function Table({
  caption,
  children,
  className,
  stack = false,
}: {
  caption: string;
  children: ReactNode;
  className?: string;
  /**
   * In a narrow container (phones, a pane) every row becomes a block of label and value pairs; cells take the
   * label from data-label. Without it the table scrolls sideways inside its frame (allowed by WCAG 1.4.10).
   */
  stack?: boolean;
}) {
  return (
    <div className={cx(styles.wrap, stack && styles.stack, className)}>
      <table className={styles.table}>
        <caption className="visually-hidden">{caption}</caption>
        {children}
      </table>
    </div>
  );
}

interface SortHeaderProps {
  label: string;
  active: boolean;
  direction: 'asc' | 'desc';
  onSort: () => void;
  align?: 'left' | 'right';
  /** What the number means, behind an "i" next to the label. */
  info?: string;
}

/** Sortable column header: a button inside the th; the th announces the order with aria-sort (6.5). */
export function SortHeader({ label, active, direction, onSort, align = 'left', info }: SortHeaderProps) {
  return (
    <th
      scope="col"
      aria-sort={active ? (direction === 'asc' ? 'ascending' : 'descending') : 'none'}
      className={align === 'right' ? styles.right : undefined}
    >
      <button type="button" className={styles.sort} onClick={onSort}>
        {label}
        <Icon name={active ? (direction === 'asc' ? 'arrow-up' : 'arrow-down') : 'arrow-up-down'} />
      </button>
      {info ? <InfoTip label={`About ${label}`}>{info}</InfoTip> : null}
    </th>
  );
}
