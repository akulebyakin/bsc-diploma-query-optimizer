import { Fragment, memo, useCallback, useMemo, useState, type KeyboardEvent, type ReactNode } from 'react';
import { Link } from 'react-router';
import {
  MeasureValue,
  ProblemStatusChip,
  ProblemTypeChip,
  ShareBar,
  endpointKey,
  partsOf,
  problemTypes,
  type ProblemFilters,
} from '@/entities/problem';
import type { ProblemSummary } from '@/shared/api';
import { cx } from '@/shared/lib/cx';
import { formatCount } from '@/shared/lib/format';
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
  fixFor?: (p: ProblemSummary) => ReactNode;
  /** How many problems of a request with too many queries are in this list, e.g. "1 of 2 problems" (ADR 0110). */
  groupNote?: (group: ProblemSummary, here: number) => string;
}

interface RowProps {
  p: ProblemSummary;
  /** What is known about the fixes of the problem. */
  fix?: ReactNode;
  /** Another finding of the query in the row above (ADR 0074). */
  follower: boolean;
  /** "2 problems" on the heading of a group (ADR 0110). */
  group?: string;
  /** The problems of the group are hidden under their heading (ADR 0111). */
  folded: boolean;
  onFold: (endpoint: string) => void;
  /** Stands under the heading of its group. */
  part: boolean;
  selected: boolean;
  showStatus: boolean;
  href: string;
  onOpen: (id: number) => void;
  onKey: (e: KeyboardEvent<HTMLTableRowElement>, id: number) => void;
}

/** Folds the problems of a group under their heading, so a long list shows its groups at a glance (ADR 0111). */
function Fold({ endpoint, folded, onFold }: Pick<RowProps, 'folded' | 'onFold'> & { endpoint: string }) {
  return (
    <button
      type="button"
      className={styles.fold}
      aria-expanded={!folded}
      aria-label={`Problems of ${endpoint}`}
      onClick={(e) => {
        e.stopPropagation();
        onFold(endpoint);
      }}
      onKeyDown={(e) => e.stopPropagation()}
    >
      <Icon name={folded ? 'chevron-right' : 'chevron-down'} />
    </button>
  );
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
  folded,
  onFold,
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
            {group ? <Fold endpoint={p.endpoint ?? ''} folded={folded} onFold={onFold} /> : null}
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
      <td className={cx(tableStyles.num, styles.share)} data-label="Share of SQL time">
        <ShareBar share={p.shareOfTime} type={p.type} />
      </td>
      <td className={cx(tableStyles.num, styles.phoneHidden)} data-label="Runs">
        {formatCount(p.calls)}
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
  folded,
  onFold,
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
          {group ? <Fold endpoint={p.endpoint ?? ''} folded={folded} onFold={onFold} /> : null}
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
  const [folded, setFolded] = useState<ReadonlySet<string>>(new Set());
  const onFold = useCallback(
    (key: string) =>
      setFolded((old) => {
        const next = new Set(old);
        if (!next.delete(key)) next.add(key);
        return next;
      }),
    [],
  );
  const sections = useMemo(() => {
    const byKey = new Map<string, ProblemSummary[]>();
    for (const p of items) {
      const key = endpointKey(p, items);
      byKey.set(key, [...(byKey.get(key) ?? []), p]);
    }
    return [...byKey].map(([key, all]) => {
      // A request with too many queries is the heading of its endpoint (ADR 0110).
      const lead = all.find((p) => partsOf(p, all).length > 0);
      const problems = all.filter((p) => p !== lead);
      return {
        key,
        lead,
        problems,
        grouped: problems.length > 1 || lead !== undefined,
        // The open problem never disappears from its list.
        folded: folded.has(key) && !problems.some((p) => p.id === selectedId),
      };
    });
  }, [items, folded, selectedId]);
  const visible = useMemo(
    () => sections.flatMap((s) => [...(s.lead ? [s.lead] : []), ...(s.folded ? [] : s.problems)]),
    [sections],
  );

  const onKey = useCallback(
    (e: KeyboardEvent<HTMLTableRowElement>, id: number) => {
      if (e.key !== 'ArrowDown' && e.key !== 'ArrowUp') return;
      const index = visible.findIndex((p) => p.id === id);
      const next = visible[index + (e.key === 'ArrowDown' ? 1 : -1)];
      if (!next) return;
      e.preventDefault();
      onOpen(next.id);
      window.requestAnimationFrame(() =>
        document.querySelector<HTMLAnchorElement>(`tr[data-problem-id="${next.id}"] a`)?.focus(),
      );
    },
    [visible, onOpen],
  );

  const ProblemRow = compact ? ShortRow : Row;
  const body = sections.map((s) => {
    const fold = <Fold endpoint={s.key} folded={s.folded} onFold={onFold} />;
    const n = s.problems.length;
    const note = (s.lead && groupNote?.(s.lead, n)) ?? `${n} ${n === 1 ? 'problem' : 'problems'}`;
    const row = (p: ProblemSummary, group: boolean) => (
      <ProblemRow
        key={p.id}
        p={p}
        group={group ? note : undefined}
        folded={s.folded}
        onFold={onFold}
        part={!group && s.grouped}
        follower={!group && p.leadProblemId !== p.id && s.problems.some((o) => o.id === p.leadProblemId)}
        selected={p.id === selectedId}
        showStatus={showStatus}
        href={hrefFor(p.id)}
        onOpen={onOpen}
        onKey={onKey}
        fix={fixFor?.(p)}
      />
    );
    return (
      <Fragment key={s.key}>
        {s.lead ? (
          row(s.lead, true)
        ) : s.grouped ? (
          <tr className={cx(styles.group, tableStyles.clickable)} onClick={() => onFold(s.key)}>
            <td colSpan={compact ? 1 : 5 + Number(showStatus)}>
              <span className={styles.heading}>
                {fold}
                <span className={tableStyles.code}>{s.key}</span>
                <span className={styles.count}>{note}</span>
              </span>
            </td>
          </tr>
        ) : null}
        {s.folded ? null : s.problems.map((p) => row(p, false))}
      </Fragment>
    );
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
        <tbody>{body}</tbody>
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
            label="Share of SQL time"
            info="How much of the database time of its endpoint this query takes. 100% means all of it: the higher the share, the more a fix gives."
            align="right"
            active={sort === 'share'}
            direction={order}
            onSort={() => onSort('share')}
          />
          <SortHeader
            label="Runs"
            info="How often the query ran in the chosen period."
            align="right"
            active={sort === 'calls'}
            direction={order}
            onSort={() => onSort('calls')}
          />
          <th scope="col">Fix</th>
          {showStatus ? <th scope="col">Status</th> : null}
        </tr>
      </thead>
      <tbody>{body}</tbody>
    </Table>
  );
}
