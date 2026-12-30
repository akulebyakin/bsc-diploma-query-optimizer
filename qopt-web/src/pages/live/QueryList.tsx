import { useState } from 'react';
import { Link } from 'react-router';
import type { QuerySort } from '@/entities/project';
import { problemTypes } from '@/entities/problem';
import type { QueryEntry, QueryStatistics } from '@/shared/api';
import { L } from '@/shared/config/messages';
import { paths } from '@/shared/config/routes';
import { formatCount } from '@/shared/lib/format';
import { Button, CodeLine, Icon } from '@/shared/ui';
import { describeStatement, writeVerb } from '@/shared/lib/statement';
import { ms, plural, totalTime } from './figures';
import { ORIGINS } from './origins';
import styles from './Monitor.module.css';

const FIRST = 10;

/** "owners by last_name": the name of an open row, whose SQL stands in the block below it. */
function nameOf(sql: string) {
  const { table, by } = describeStatement(sql);
  const verb = /^\s*select count\(/i.test(sql) ? 'count' : writeVerb(sql);
  return [verb, table ?? 'query', by ? `by ${by}` : null].filter(Boolean).join(' ');
}

/** The figure that the list is sorted by, and one that explains it. */
const FIGURES: Record<QuerySort, (q: QueryEntry) => [string, string]> = {
  TIME: ({ figures: f }) => [totalTime(f.totalMs), plural(f.executions, 'run', formatCount)],
  SLOWEST: ({ figures: f }) => [ms(f.meanMs ?? 0), `p95 ${ms(f.p95Ms ?? 0)}`],
  FREQUENT: ({ figures: f }) => [formatCount(f.executions), `${ms(f.meanMs ?? 0)} each`],
};

/** Queries in the wanted order; a row opens to the whole SQL and its place in the code. */
export function QueryList({
  projectId,
  data,
  sort,
  hrefFor,
}: {
  projectId: number;
  data: QueryStatistics;
  sort: QuerySort;
  hrefFor: (endpoint: string) => string;
}) {
  const [all, setAll] = useState(false);
  const [open, setOpen] = useState<string | null>(null);
  if (data.queries.length === 0) return <p className={styles.none}>{L.NO_PERIOD_QUERIES}</p>;
  return (
    <>
      <ul className={styles.rows} aria-label="Queries">
        {(all ? data.queries : data.queries.slice(0, FIRST)).map((q) => {
          const key = `${q.id} ${q.endpoint ?? ''} ${q.placeInCode ?? ''}`;
          return (
            <QueryRow
              key={key}
              projectId={projectId}
              query={q}
              sort={sort}
              open={open === key}
              onToggle={() => setOpen(open === key ? null : key)}
              hrefFor={hrefFor}
            />
          );
        })}
      </ul>
      {!all && data.queries.length > FIRST ? (
        <Button onClick={() => setAll(true)}>{`Show ${data.queries.length}`}</Button>
      ) : null}
    </>
  );
}

function QueryRow({
  projectId,
  query: q,
  sort,
  open,
  onToggle,
  hrefFor,
}: {
  projectId: number;
  query: QueryEntry;
  sort: QuerySort;
  open: boolean;
  onToggle: () => void;
  hrefFor: (endpoint: string) => string;
}) {
  const [value, note] = FIGURES[sort](q);
  const { label, color } = ORIGINS[q.origin];
  return (
    <li>
      <button type="button" className={styles.row} aria-expanded={open} onClick={onToggle}>
        <i className={styles.dot} style={{ background: color }} />
        <span className={styles.what}>
          {open ? <b>{nameOf(q.query)}</b> : <code>{q.query}</code>}
          <span className={styles.caption} hidden={open}>
            <span className="visually-hidden">{`${label}: `}</span>
            <span className={styles.endpoint}>{q.endpoint ?? 'Outside any request'}</span>{' '}
            {q.problems[0] ? (
              <span className={styles.problem}>{problemTypes[q.problems[0].type].label}</span>
            ) : null}
          </span>
        </span>
        <span className={styles.number}>
          {value}
          <span className={styles.caption}>{note}</span>
        </span>
        <Icon name="chevron-down" />
      </button>
      {open ? (
        <div className={styles.more}>
          <CodeLine code={q.query} copyLabel="Copy SQL" />
          <dl>
            <Fact label="Average" value={ms(q.figures.meanMs ?? 0)} />
            <Fact label="p95" value={ms(q.figures.p95Ms ?? 0)} />
            <Fact label="Slowest" value={ms(q.figures.maxMs ?? 0)} />
            {q.figures.failed > 0 ? <Fact label="Failed" value={formatCount(q.figures.failed)} /> : null}
          </dl>
          {q.problems.length > 0 ? (
            <div className={styles.found}>
              {q.problems.map((p) => (
                <Link key={p.id} to={paths.problem(projectId, p.id)}>
                  <Icon name="circle-alert" />
                  {problemTypes[p.type].long}
                  <Icon name="chevron-right" />
                </Link>
              ))}
            </div>
          ) : null}
          <div className={styles.from}>
            {q.endpoint ? <Link to={hrefFor(q.endpoint)}>{q.endpoint}</Link> : null}
            {q.placeInCode ? <code>{q.placeInCode}</code> : null}
          </div>
        </div>
      ) : null}
    </li>
  );
}

function Fact({ label, value }: { label: string; value: string }) {
  return (
    <div>
      <dt>{label}</dt>
      <dd>{value}</dd>
    </div>
  );
}
