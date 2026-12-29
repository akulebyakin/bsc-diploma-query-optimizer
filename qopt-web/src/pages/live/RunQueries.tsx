import { useId, useState } from 'react';
import { useRunQueries, type AnalyticsPeriod, type AnalyticsSource } from '@/entities/project';
import type { RunQueries as Data, RunQueryBar } from '@/shared/api';
import { L } from '@/shared/config/messages';
import {
  formatCount,
  formatDate,
  formatQueries,
  formatShare,
  formatTimeWithSeconds,
} from '@/shared/lib/format';
import { useDelayedFlag } from '@/shared/lib/hooks';
import { describeStatement, writeVerb } from '@/shared/lib/statement';
import { Button, CodeLine, Icon, InfoTip, InlineError, SegmentedControl, SkeletonRows } from '@/shared/ui';
import { ms, plural } from './figures';
import styles from './RunQueries.module.css';

type View = 'AVERAGE' | 'TYPICAL' | 'SLOWEST' | 'LATEST';
const VIEWS: { value: View; label: string }[] = [
  { value: 'AVERAGE', label: 'Average' },
  { value: 'TYPICAL', label: 'Typical' },
  { value: 'SLOWEST', label: 'Slowest' },
  { value: 'LATEST', label: 'Latest' },
];
/** Longer lists start with this many queries. */
const FIRST = 12;

interface Row {
  query: string;
  placeInCode?: string | null;
  executions: number;
  durationMs: number;
  rowsRead?: number | null;
  /** Below 1 for a query that some runs do not execute; only on average. */
  shareOfRuns?: number;
  bars?: RunQueryBar[];
}

/** The rows of a view and the length of its time axis; no axis for the average, whose bars compare the times. */
function rowsOf(data: Data, view: View): { rows: Row[]; omitted: number; axis: number | null } {
  if (view === 'AVERAGE') return { rows: data.average, omitted: data.omittedQueries, axis: null };
  const run = data.recorded.find((r) => r.choice === view);
  const last = Math.max(0, ...(run?.queries ?? []).flatMap((q) => q.bars.map((b) => b.endMs)));
  // starts are exact to a millisecond only, so the last query may seem to end after the run
  return {
    rows: run?.queries ?? [],
    omitted: run?.omittedQueries ?? 0,
    axis: Math.max(run?.durationMs ?? 0, last) || 1,
  };
}

/** The queries of a typical or the slowest run on a time axis, or of all runs on average (ADR 0101). */
export function RunQueries({
  projectId,
  endpoint,
  period,
  source,
}: {
  projectId: number;
  endpoint: string;
  period: AnalyticsPeriod;
  source: AnalyticsSource;
}) {
  const { data, isPending, isError, isFetching, refetch } = useRunQueries(projectId, {
    period,
    source,
    endpoint,
  });
  const [view, setView] = useState<View>('TYPICAL');
  const skeleton = useDelayedFlag(isPending);
  const empty = data?.average.length === 0 && data.latest.length === 0;
  const run = data?.recorded.find((r) => r.choice === view);
  return (
    <section className={styles.root} aria-label="Queries">
      <div className={styles.head}>
        <h3>
          Queries
          {data && !empty ? (
            <InfoTip label="About these queries">{L.QUERIES_HINT(formatCount(data.runs))}</InfoTip>
          ) : null}
        </h3>
        {data && !empty ? (
          <SegmentedControl
            legend="Run"
            name="live-run"
            value={view}
            options={VIEWS}
            onChange={setView}
            hideLegend
          />
        ) : null}
      </div>
      {isError ? (
        <InlineError noun="queries" onRetry={() => void refetch()} retrying={isFetching} />
      ) : !data ? (
        skeleton ? (
          <SkeletonRows rows={3} label="Loading queries" />
        ) : null
      ) : empty ? (
        <p className={styles.secondary}>{L.NO_QUERIES}</p>
      ) : (
        <>
          {run ? <p className={styles.secondary}>{`Ran ${when(run.startedAt)}`}</p> : null}
          {view === 'LATEST' ? (
            <LatestRuns runs={data.latest} />
          ) : (
            <QueryList key={view} {...rowsOf(data, view)} />
          )}
        </>
      )}
    </section>
  );
}

const when = (at: string) => `${formatDate(at)}, ${formatTimeWithSeconds(at)}`;

/** The last runs with their time: a person who has just opened a page finds that request here (ADR 0111). */
function LatestRuns({ runs }: { runs: Data['latest'] }) {
  return (
    <ol className={styles.list}>
      {runs.map((r, i) => (
        <li key={`${r.startedAt} ${i}`} className={styles.latest}>
          <time dateTime={r.startedAt}>{when(r.startedAt)}</time>
          <span className={styles.secondary}>
            {r.queries === 1 ? '1 query' : `${formatCount(r.queries)} queries`}
          </span>
          <span className={styles.time}>
            {r.durationMs == null ? `DB ${ms(r.databaseMs)}` : ms(r.durationMs)}
          </span>
        </li>
      ))}
    </ol>
  );
}

function QueryList({ rows, omitted, axis }: { rows: Row[]; omitted: number; axis: number | null }) {
  const [all, setAll] = useState(false);
  const longest = Math.max(...rows.map((r) => r.durationMs)) || 1;
  if (rows.length === 0) return <p className={styles.secondary}>{L.NO_QUERIES}</p>;
  return (
    <>
      <ol className={styles.list}>
        {(all ? rows : rows.slice(0, FIRST)).map((row, i) => (
          <QueryRow key={i} row={row} axis={axis} longest={longest} />
        ))}
      </ol>
      {axis === null ? null : (
        <div className={styles.axis} aria-hidden="true">
          <span>0</span>
          <span>{ms(axis)}</span>
        </div>
      )}
      {!all && rows.length > FIRST ? (
        <Button onClick={() => setAll(true)}>{`Show all ${rows.length} queries`}</Button>
      ) : omitted > 0 ? (
        <p
          className={styles.secondary}
        >{`${omitted} more ${omitted === 1 ? 'query' : 'queries'} not shown`}</p>
      ) : null}
    </>
  );
}

function QueryRow({ row, axis, longest }: { row: Row; axis: number | null; longest: number }) {
  const [open, setOpen] = useState(false);
  const id = useId();
  const { table, by } = describeStatement(row.query);
  const verb = writeVerb(row.query);
  const repeated = row.executions >= 2 || undefined;
  const bars =
    axis === null
      ? [{ left: 0, width: row.durationMs / longest }]
      : (row.bars ?? []).map((b) => ({ left: b.startMs / axis, width: (b.endMs - b.startMs) / axis }));
  const rows =
    row.rowsRead == null
      ? null
      : `${plural(row.rowsRead, 'row')}${row.executions > 1 && row.rowsRead > 0 ? ' each' : ''}`;
  return (
    <li>
      <button
        type="button"
        className={styles.row}
        aria-expanded={open}
        aria-controls={open ? id : undefined}
        onClick={() => setOpen(!open)}
      >
        <span className={styles.line}>
          <span className={styles.name}>
            {verb ? `${verb} ` : null}
            <b>{table ?? 'query'}</b>
            {by ? ` by ${by}` : null}
          </span>
          {row.executions > 1 ? (
            <span
              className={styles.times}
              data-repeated={repeated}
            >{`×${formatQueries(row.executions)}`}</span>
          ) : null}
          {row.shareOfRuns !== undefined && row.shareOfRuns < 0.995 ? (
            <span className={styles.secondary}>{`in ${formatShare(row.shareOfRuns)} of runs`}</span>
          ) : null}
          <span className={styles.time}>{ms(row.durationMs)}</span>
          <Icon name={open ? 'chevron-down' : 'chevron-right'} />
        </span>
        <span className={styles.track} data-repeated={repeated} aria-hidden="true">
          {bars.map((b, i) => (
            <span key={i} style={{ left: `${b.left * 100}%`, width: `${b.width * 100}%` }} />
          ))}
        </span>
      </button>
      {open ? (
        <div id={id} className={styles.more}>
          <CodeLine code={row.query} copyLabel="Copy the query" />
          <span>{[row.placeInCode, rows].filter(Boolean).join(' · ')}</span>
        </div>
      ) : null}
    </li>
  );
}
