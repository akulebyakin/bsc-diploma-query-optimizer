import { memo, useCallback, type KeyboardEvent } from 'react';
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
import { formatCount } from '@/shared/lib/format';
import { Icon, SortHeader, Sparkline, Table, tableStyles, toneColor } from '@/shared/ui';
import styles from './ProblemsTable.module.css';

const NOT_IN_CODE: Partial<Record<ProblemSummary['type'], string>> = {
  DUPLICATE_INDEX: 'Database schema',
  OPEN_SESSION_IN_VIEW: 'Application setting',
};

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
}

interface RowProps {
  p: ProblemSummary;
  /** Another finding of the query in the row above (ADR 0074). */
  follower: boolean;
  selected: boolean;
  showStatus: boolean;
  href: string;
  onOpen: (id: number) => void;
  onKey: (e: KeyboardEvent<HTMLTableRowElement>, id: number) => void;
}

const Row = memo(function Row({ p, follower, selected, showStatus, href, onOpen, onKey }: RowProps) {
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
          {p.placeInCode ? (
            <span className={cx(tableStyles.code, styles.placeSub, styles.phoneHidden)}>{p.placeInCode}</span>
          ) : null}
        </div>
      </td>
      <td className={cx(tableStyles.code, styles.placeCol, styles.phoneHidden)} data-label="Place in code">
        {p.placeInCode ?? NOT_IN_CODE[p.type] ?? 'No application frame'}
      </td>
      <td className={cx(tableStyles.num, styles.phoneHidden)} data-label="Calls">
        <span className={styles.calls}>
          <Sparkline
            values={p.activity}
            color={toneColor(problemTypes[p.type].tone)}
            className={styles.spark}
          />
          <span className={styles.callsValue}>{formatCount(p.calls)}</span>
        </span>
      </td>
      <td className={cx(tableStyles.num, styles.share)} data-label="Share of time">
        <ShareBar share={p.shareOfTime} type={p.type} />
      </td>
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
  // The strong warning colour is for bars; as text it is too light.
  const wontFix = p.status === 'WONT_FIX';
  const color = wontFix
    ? 'var(--color-text-secondary)'
    : type.tone === 'warning'
      ? 'var(--color-warning-text)'
      : toneColor(type.tone);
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
      <td className={cx(follower && styles.follower)}>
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
            {follower || p.endpoint ? (
              <span className={styles.shortEndpoint}>{follower ? 'Same cause as above' : p.endpoint}</span>
            ) : null}
            {showStatus && p.status !== 'OPEN' ? (
              <span className={styles.shortEndpoint}>{wontFix ? "Won't fix" : 'No longer found'}</span>
            ) : null}
          </span>
          {p.measure ? (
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

  const rows = items.map((p) => ({
    p,
    follower: p.leadProblemId !== p.id && items.some((other) => other.id === p.leadProblemId),
    selected: p.id === selectedId,
    showStatus,
    href: hrefFor(p.id),
    onOpen,
    onKey,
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
          <th scope="col" className={styles.placeCol}>
            Place in code
          </th>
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
        {rows.map((row) => (
          <Row key={row.p.id} {...row} />
        ))}
      </tbody>
    </Table>
  );
}
