import { memo, useCallback, type KeyboardEvent } from 'react';
import { Link } from 'react-router';
import { ProblemStatusChip, ProblemTypeChip, ShareBar, type ProblemFilters } from '@/entities/problem';
import type { ProblemSummary } from '@/shared/api';
import { cx } from '@/shared/lib/cx';
import { formatCount } from '@/shared/lib/format';
import { SortHeader, Table, tableStyles } from '@/shared/ui';
import styles from './ProblemsTable.module.css';

interface Props {
  items: ProblemSummary[];
  selectedId: number | null;
  /** Narrow layout while the detail pane is open: place in code under the title instead of its own column (5.5). */
  compact: boolean;
  /** The status column is shown only when the list mixes statuses ("All"); otherwise the status tab names it. */
  showStatus: boolean;
  sort: ProblemFilters['sort'];
  order: ProblemFilters['order'];
  hrefFor: (id: number) => string;
  onOpen: (id: number) => void;
  onSort: (sort: ProblemFilters['sort']) => void;
}

const Row = memo(function Row({
  p,
  selected,
  compact,
  showStatus,
  href,
  onOpen,
  onKey,
}: {
  p: ProblemSummary;
  selected: boolean;
  compact: boolean;
  showStatus: boolean;
  href: string;
  onOpen: (id: number) => void;
  onKey: (e: KeyboardEvent<HTMLTableRowElement>, id: number) => void;
}) {
  return (
    <tr
      data-problem-id={p.id}
      className={cx(tableStyles.clickable, selected && tableStyles.selected)}
      aria-selected={selected}
      onClick={() => onOpen(p.id)}
      onKeyDown={(e) => onKey(e, p.id)}
    >
      <td className={styles.problem}>
        <span className={styles.titleLine}>
          <ProblemTypeChip type={p.type} />
          <Link
            className={tableStyles.rowLink}
            to={href}
            onClick={(e) => e.stopPropagation()}
            aria-current={selected ? 'true' : undefined}
          >
            {p.title}
          </Link>
        </span>
        <span className={compact ? tableStyles.code : styles.summary}>
          {compact ? p.placeInCode : p.summary}
        </span>
      </td>
      {compact ? null : (
        <td className={tableStyles.code} data-label="Place in code">
          {p.placeInCode ?? 'No application frame'}
        </td>
      )}
      <td className={tableStyles.num} data-label="Calls">
        {formatCount(p.calls)}
      </td>
      <td className={tableStyles.num} data-label="Share of time">
        <ShareBar share={p.shareOfTime} />
      </td>
      {showStatus ? (
        <td data-label="Status">
          <ProblemStatusChip status={p.status} />
        </td>
      ) : null}
    </tr>
  );
});

/** SCR-05 table: whole row opens the problem; the title is the link for keyboard users; Up/Down step through rows. */
export function ProblemsTable({
  items,
  selectedId,
  compact,
  showStatus,
  sort,
  order,
  hrefFor,
  onOpen,
  onSort,
}: Props) {
  const onKey = useCallback(
    (e: KeyboardEvent<HTMLTableRowElement>, id: number) => {
      if (e.key !== 'ArrowDown' && e.key !== 'ArrowUp') return;
      const index = items.findIndex((p) => p.id === id);
      const next = items[index + (e.key === 'ArrowDown' ? 1 : -1)];
      if (!next) return;
      e.preventDefault();
      onOpen(next.id);
      window.requestAnimationFrame(() =>
        document.querySelector<HTMLAnchorElement>(`tr[data-problem-id="${next.id}"] a`)?.focus(),
      );
    },
    [items, onOpen],
  );

  return (
    <Table caption="Problems, sorted by the chosen column" stack>
      <thead>
        <tr>
          <th scope="col">Problem</th>
          {compact ? null : <th scope="col">Place in code</th>}
          <SortHeader
            label="Calls"
            align="right"
            active={sort === 'calls'}
            direction={order}
            onSort={() => onSort('calls')}
          />
          <SortHeader
            label="Share of time"
            align="right"
            active={sort === 'share'}
            direction={order}
            onSort={() => onSort('share')}
          />
          {showStatus ? <th scope="col">Status</th> : null}
        </tr>
      </thead>
      <tbody>
        {items.map((p) => (
          <Row
            key={p.id}
            p={p}
            selected={p.id === selectedId}
            compact={compact}
            showStatus={showStatus}
            href={hrefFor(p.id)}
            onOpen={onOpen}
            onKey={onKey}
          />
        ))}
      </tbody>
    </Table>
  );
}
