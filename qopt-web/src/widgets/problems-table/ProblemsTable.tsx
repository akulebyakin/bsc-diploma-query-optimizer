import { memo, useCallback, type KeyboardEvent, type ReactNode } from 'react';
import { Link } from 'react-router';
import {
  MeasureValue,
  ProblemStatusChip,
  ProblemTypeChip,
  ShareBar,
  groupOf,
  partsOf,
  problemTypes,
  type ProblemFilters,
} from '@/entities/problem';
import type { ProblemSummary } from '@/shared/api';
import { cx } from '@/shared/lib/cx';
import { Icon, SortHeader, Table, tableStyles, toneColor } from '@/shared/ui';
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
  /** How many problems of a group are in this list, e.g. "1 of 2 problems" (ADR 0110). */
  groupNote?: (group: ProblemSummary) => string;
}

interface RowProps {
  p: ProblemSummary;
  /** What is known about the fixes of the problem. */
  fix?: ReactNode;
  /** Another finding of the query in the row above (ADR 0074). */
  follower: boolean;
  /** "2 problems" on the heading of a group (ADR 0110). */
  group?: string;
  /** Stands under the heading of its group. */
  part: boolean;
  selected: boolean;
  showStatus: boolean;
  href: string;
  onOpen: (id: number) => void;
  onKey: (e: KeyboardEvent<HTMLTableRowElement>, id: number) => void;
}

const Row = memo(function Row({
  p,
  follower,
  group,
  part,
  selected,
  showStatus,
  href,
  onOpen,
  onKey,
  fix,
}: RowProps) {
  return (
    <tr
      data-problem-id={p.id}
      className={cx(
        tableStyles.clickable,
        selected && tableStyles.selected,
        p.status === 'WONT_FIX' && styles.wontFix,
        group && styles.group,
      )}
      aria-selected={selected}
      onClick={() => onOpen(p.id)}
      onKeyDown={(e) => onKey(e, p.id)}
    >
      <td className={cx(styles.problem, part && styles.part, follower && styles.follower)}>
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
          {follower ? (
            <span className={styles.note}>Same cause as above</span>
          ) : p.endpoint && !part ? (
            <span className={cx(tableStyles.code, styles.endpoint)}>{p.endpoint}</span>
          ) : null}
        </div>
      </td>
      <td className={cx(tableStyles.num, styles.phoneHidden)} data-label="Found">
        <b>{p.measure ? <MeasureValue measure={p.measure} /> : '–'}</b>
      </td>
      <td className={cx(tableStyles.num, styles.share)} data-label="Share of time">
        <ShareBar share={p.shareOfTime} type={p.type} />
      </td>
      <td data-label="Fix">{group ?? fix}</td>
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
  group,
  part,
  selected,
  showStatus,
  href,
  onOpen,
  onKey,
}: RowProps) {
  const type = problemTypes[p.type];
  const wontFix = p.status === 'WONT_FIX';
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
      <td className={cx(group && styles.group, part && styles.part, follower && styles.shortFollower)}>
        <span className={styles.shortBody}>
          <span
            className={styles.shortIcon}
            style={{ color: wontFix ? undefined : toneColor(type.tone) }}
            title={type.long}
          >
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
              <span className={styles.note}>Same cause as above</span>
            ) : p.endpoint && !part ? (
              <span className={styles.shortEndpoint}>{p.endpoint}</span>
            ) : null}
            {group ? <span className={styles.note}>{group}</span> : null}
            {showStatus && p.status !== 'OPEN' ? (
              <span className={styles.shortEndpoint}>{wontFix ? 'Rejected' : 'Fixed'}</span>
            ) : null}
          </span>
          {p.measure && !follower ? (
            <span className={styles.shortValue}>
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
  groupNote,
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

  const inGroup = (p: ProblemSummary) => groupOf(p, items) !== undefined;
  const rows = items.map((p) => {
    const parts = partsOf(p, items).length;
    const lead = items.find((other) => other.id === p.leadProblemId && other.id !== p.id);
    const follower = parts === 0 && lead !== undefined && partsOf(lead, items).length === 0;
    return {
      p,
      follower,
      group: parts > 0 ? (groupNote?.(p) ?? `${parts} ${parts === 1 ? 'problem' : 'problems'}`) : undefined,
      part: inGroup(p) || (follower && inGroup(lead)),
      selected: p.id === selectedId,
      showStatus,
      href: hrefFor(p.id),
      onOpen,
      onKey,
      fix: fixFor?.(p),
    };
  });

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
