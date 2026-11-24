import type { ReactNode } from 'react';
import { cx } from '@/shared/lib/cx';
import { Icon } from './Icon';
import styles from './Table.module.css';

export function Table({
  caption,
  children,
  className,
}: {
  caption: string;
  children: ReactNode;
  className?: string;
}) {
  return (
    <div className={cx(styles.wrap, className)}>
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
}

/** Sortable column header: a button inside the th; the th announces the order with aria-sort (6.5). */
export function SortHeader({ label, active, direction, onSort, align = 'left' }: SortHeaderProps) {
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
    </th>
  );
}
