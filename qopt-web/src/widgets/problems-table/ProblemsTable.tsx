import { memo, useCallback, type KeyboardEvent } from 'react';
import { Link } from 'react-router';
import {
  ProblemStatusChip,
  ProblemTypeChip,
  ShareBar,
  problemTypes,
  type ProblemFilters,
} from '@/entities/problem';
import type { ProblemSummary } from '@/shared/api';
import { cx } from '@/shared/lib/cx';
import { formatCount } from '@/shared/lib/format';
import { SortHeader, Sparkline, Table, tableStyles, toneColor } from '@/shared/ui';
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
  /** Short name of the period, e.g. "24 h", shown in the Calls header (ADR 0061). */
  periodLabel?: string;
}

const Row = memo(function Row({
  p,
  follower,
  selected,
  compact,
  showStatus,
  href,
  onOpen,
  onKey,
}: {
  p: ProblemSummary;
  /** Another finding of the query in the row above (ADR 0074). */
  follower: boolean;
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
      <td className={cx(styles.problem, follower && styles.follower)}>
        <div className={styles.problemBody}>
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
          {follower || p.endpoint ? (
            <span className={cx(tableStyles.code, styles.endpoint)}>
              {follower ? 'Same query as above' : p.endpoint}
            </span>
          ) : null}
          {p.placeInCode ? (
            <span
              className={cx(
                tableStyles.code,
                styles.placeSub,
                compact && styles.placeSubShown,
                styles.phoneHidden,
              )}
            >
              {p.placeInCode}
            </span>
          ) : null}
        </div>
      </td>
      {compact ? null : (
        <td className={cx(tableStyles.code, styles.placeCol, styles.phoneHidden)} data-label="Place in code">
          {p.placeInCode ?? 'No application frame'}
        </td>
      )}
      <td className={cx(tableStyles.num, styles.phoneHidden)} data-label="Calls">
        <span className={styles.calls}>
          {compact ? null : (
            <Sparkline
              values={p.activity}
              color={toneColor(problemTypes[p.type].tone)}
              className={styles.spark}
            />
          )}
          <span className={styles.callsValue}>{formatCount(p.calls)}</span>
        </span>
      </td>
      <td className={cx(tableStyles.num, styles.share)} data-label="Share of time">
        <ShareBar share={p.shareOfTime} type={p.type} compact={compact} />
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
  periodLabel,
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
          {compact ? null : (
            <th scope="col" className={styles.placeCol}>
              Place in code
            </th>
          )}
          <SortHeader
            label={periodLabel ? `Calls, ${periodLabel}` : 'Calls'}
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
            follower={p.leadProblemId !== p.id && items.some((other) => other.id === p.leadProblemId)}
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
