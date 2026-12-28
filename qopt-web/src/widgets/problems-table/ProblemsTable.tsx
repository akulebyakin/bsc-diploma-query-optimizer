import { memo, useCallback, type KeyboardEvent, type ReactNode } from 'react';
import { Link } from 'react-router';
import {
  MeasureValue,
  ProblemStatusChip,
  ProblemTypeChip,
  ShareBar,
  problemTypes,
  type ProblemFilters,
} from '@/entities/problem';
import type { ProblemSummary } from '@/shared/api';
import { cx } from '@/shared/lib/cx';
import { Icon, SortHeader, Table, tableStyles } from '@/shared/ui';
import styles from './ProblemsTable.module.css';

interface Props {
  items: ProblemSummary[];
  selectedId: number | null;
  /** The short list beside an open problem (ADR 0081): type icon, title, endpoint and one number, no sort headers. */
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
  fixFor?: (p: ProblemSummary) => ReactNode;
}

interface RowProps {
  p: ProblemSummary;
  /** Prototype: what is known about the fixes of the problem. */
  fix?: ReactNode;
  /** Another finding of the query in the row above (ADR 0074). */
  follower: boolean;
  selected: boolean;
  showStatus: boolean;
  href: string;
  onOpen: (id: number) => void;
  onKey: (e: KeyboardEvent<HTMLTableRowElement>, id: number) => void;
}

const Row = memo(function Row({ p, follower, selected, showStatus, href, onOpen, onKey, fix }: RowProps) {
  return (
    <tr
      data-problem-id={p.id}
      className={cx(
        tableStyles.clickable,
        selected && tableStyles.selected,
        p.status === 'WONT_FIX' && styles.wontFix,
      )}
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
              {follower ? 'Same cause as above' : p.endpoint}
            </span>
          ) : null}
        </div>
      </td>
      <td className={cx(tableStyles.num, styles.phoneHidden)} data-label="Found">
        <b>{p.measure ? <MeasureValue measure={p.measure} /> : '–'}</b>
      </td>
      <td className={cx(tableStyles.num, styles.share)} data-label="Share of time">
        <ShareBar share={p.shareOfTime} type={p.type} />
      </td>
      <td data-label="Fix">{fix}</td>
      {showStatus ? (
        <td data-label="Status">
          <ProblemStatusChip status={p.status} />
        </td>
      ) : null}
    </tr>
  );
});

/** Row of the short list beside an open problem (ADR 0081). */
const ShortRow = memo(function ShortRow({
  p,
  follower,
  selected,
  showStatus,
  href,
  onOpen,
  onKey,
}: RowProps) {
  const type = problemTypes[p.type];
  const wontFix = p.status === 'WONT_FIX';
  const color = wontFix ? 'var(--color-text-secondary)' : 'var(--color-text-primary)';
  return (
    <tr
      data-problem-id={p.id}
      className={cx(
        tableStyles.clickable,
        styles.short,
        selected && styles.shortSelected,
        wontFix && styles.wontFix,
      )}
      aria-selected={selected}
      onClick={() => onOpen(p.id)}
      onKeyDown={(e) => onKey(e, p.id)}
    >
      <td className={cx(follower && styles.shortFollower)}>
        <span className={styles.shortBody}>
          <span className={styles.shortIcon} style={{ color }} title={type.long}>
            <Icon name={type.icon} />
          </span>
          <span className={styles.shortText}>
            <Link
              className={styles.shortTitle}
              to={href}
              onClick={(e) => e.stopPropagation()}
              aria-current={selected ? 'true' : undefined}
            >
              {p.title}
            </Link>
            {follower ? (
              <span className="visually-hidden">Same cause as above</span>
            ) : p.endpoint ? (
              <span className={styles.shortEndpoint}>{p.endpoint}</span>
            ) : null}
            {showStatus && p.status !== 'OPEN' ? (
              <span className={styles.shortEndpoint}>{wontFix ? "Won't fix" : 'No longer found'}</span>
            ) : null}
          </span>
          {p.measure && !follower ? (
            <span className={styles.shortValue} style={{ color }}>
              <MeasureValue measure={p.measure} />
            </span>
          ) : null}
        </span>
      </td>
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
  fixFor,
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

  const rows = items.map((p) => ({
    p,
    follower: p.leadProblemId !== p.id && items.some((other) => other.id === p.leadProblemId),
    selected: p.id === selectedId,
    showStatus,
    href: hrefFor(p.id),
    onOpen,
    onKey,
    fix: fixFor?.(p),
  }));

  if (compact)
    return (
      <Table caption="Problems">
        <thead className={styles.shortHead}>
          <tr>
            <th scope="col">
              <span className="visually-hidden">Problem</span>
            </th>
          </tr>
        </thead>
        <tbody>
          {rows.map((row) => (
            <ShortRow key={row.p.id} {...row} />
          ))}
        </tbody>
      </Table>
    );

  return (
    <Table caption="Problems, sorted by the chosen column" stack>
      <thead>
        <tr>
          <th scope="col">Problem</th>
          <th scope="col" className={cx(tableStyles.num, styles.phoneHidden)}>
            In one request
          </th>
          <SortHeader
            label="Share of time"
            align="right"
            active={sort === 'share'}
            direction={order}
            onSort={() => onSort('share')}
          />
          <th scope="col">Fix</th>
          {showStatus ? <th scope="col">Status</th> : null}
        </tr>
      </thead>
      <tbody>
        {rows.map((row) => (
          <Row key={row.p.id} {...row} />
        ))}
      </tbody>
    </Table>
  );
}
