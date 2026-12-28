import type { CSSProperties } from 'react';
import type { ComparedWork, VersionTest } from '@/shared/api';
import { cx } from '@/shared/lib/cx';
import { formatHeld, formatQueries, formatWholeMs } from '@/shared/lib/format';
import { Chip, CodeLine, Icon, InfoTip, Table } from '@/shared/ui';
import { workOf, type Row } from './comparison';
import styles from './VersionsPage.module.css';

type Figures = NonNullable<ComparedWork['before']>;
/** The two versions by name. */
export interface Pair {
  before: string;
  after: string;
}

const sides = (work: ComparedWork) => [work.before, work.after].filter((f): f is Figures => f !== undefined);
/** Whole times are compared only when every version that ran the work measured them. */
const isWhole = (work: ComparedWork) => sides(work).every((f) => f.responseMs != null);
const timeOf = (figures: Figures, whole: boolean) =>
  whole ? (figures.responseMs ?? figures.databaseMs) : figures.databaseMs;
const longestOf = (rows: readonly Row[]) =>
  Math.max(...rows.flatMap(({ work: w }) => sides(w).map((f) => timeOf(f, isWhole(w)))), 0);
const captionOf = ({ before, after }: Pair) => `Work of ${before} and ${after}`;

export function Legend({ rows }: { rows: readonly Row[] }) {
  return (
    <p className={styles.legend}>
      <span>
        <span className={styles.swatch} data-part="database" />
        Database
      </span>
      {rows.some(({ work }) => isWhole(work)) ? (
        <span>
          <span className={styles.swatch} data-part="application" />
          Application
        </span>
      ) : null}
    </p>
  );
}

export function WorkTable({ rows, pair }: { rows: readonly Row[]; pair: Pair }) {
  const longest = longestOf(rows);
  const tested = rows.some((r) => r.test);
  return (
    <Table caption={captionOf(pair)} className={cx(styles.table, tested && styles.tested)}>
      <colgroup>
        <col className={styles.nameCol} />
        <col className={styles.queriesCol} />
        <col className={styles.timeCol} />
        {tested ? <col className={styles.resultCol} /> : null}
        <col />
      </colgroup>
      <thead>
        <tr>
          <th scope="col">Work</th>
          <th scope="col">Queries</th>
          <th scope="col">Time per run</th>
          {tested ? <th scope="col">Result</th> : null}
          <th scope="col">Verdict</th>
        </tr>
      </thead>
      <tbody>
        {rows.map(({ key, work, outcome, test }) => (
          <tr key={key}>
            <th scope="row">
              <Name work={work} test={test} />
            </th>
            <td>
              <Queries work={work} />
            </td>
            <td>
              <Times work={work} longest={longest} pair={pair} />
            </td>
            {test ? (
              <td>
                <Result test={test} />
              </td>
            ) : null}
            <td>
              <Verdict outcome={outcome} />
            </td>
          </tr>
        ))}
      </tbody>
    </Table>
  );
}

/** Phone: one card per work. */
export function WorkList({ rows, pair }: { rows: readonly Row[]; pair: Pair }) {
  const longest = longestOf(rows);
  return (
    <ul className={styles.list} aria-label={captionOf(pair)}>
      {rows.map(({ key, work, outcome, test }) => (
        <li key={key} className={styles.item}>
          <Name work={work} test={test} />
          <div className={styles.itemFigures}>
            <Times work={work} longest={longest} pair={pair} />
            <div className={styles.itemQueries}>
              <span className={styles.caption} aria-hidden="true">
                Queries
              </span>
              <Queries work={work} />
            </div>
          </div>
          <Verdict outcome={outcome} />
        </li>
      ))}
    </ul>
  );
}

function Name({ work, test }: { work: ComparedWork; test?: VersionTest }) {
  const { name, kind } = workOf(work.name);
  return (
    <span className={styles.name}>
      <span>
        {name}
        {test?.scenario ? <InfoTip label="Test data">{test.scenario}</InfoTip> : null}
      </span>
      {kind === 'Request' ? null : <span className={styles.caption}>{kind}</span>}
      {test && test.changedStatements.length > 0 ? <ChangedQueries test={test} /> : null}
    </span>
  );
}

/** Which queries were added or left out, closed until somebody asks. */
function ChangedQueries({ test }: { test: VersionTest }) {
  return (
    <details className={styles.changed}>
      <summary>{`Changed queries: ${test.changedStatements.length}`}</summary>
      <ul>
        {test.changedStatements.map(({ sql, before, after }) => (
          <li key={sql}>
            <span>
              <span className="visually-hidden">{`Per run: ${before}, then ${after}`}</span>
              <span aria-hidden="true">{`${before} → ${after}`}</span>
            </span>
            <CodeLine code={sql} copyLabel="Copy the query" />
          </li>
        ))}
      </ul>
    </details>
  );
}

function Result({ test }: { test: VersionTest }) {
  const same = test.differentFields.length === 0;
  return <span className={same ? undefined : styles.different}>{same ? 'Same' : 'Different'}</span>;
}

/** Work that sends a changed query and has no test; nothing is shown when there is none. */
export function NotTested({ names, info }: { names: readonly string[]; info: string }) {
  if (names.length === 0) return null;
  return (
    <section className={styles.notTested} aria-labelledby="versions-not-tested">
      <div className={styles.notTestedHead}>
        <Icon name="triangle-alert" />
        <h2 id="versions-not-tested">{`Not tested: ${names.length}`}</h2>
        <InfoTip label="What this means">{info}</InfoTip>
      </div>
      <ul>
        {names.map((endpoint) => {
          const { name, kind } = workOf(endpoint);
          return (
            <li key={endpoint}>
              <span>{name}</span>
              {kind === 'Request' ? null : <span className={styles.caption}>{kind}</span>}
            </li>
          );
        })}
      </ul>
    </section>
  );
}

function Queries({ work }: { work: ComparedWork }) {
  const [before, after] = [work.before, work.after].map((f) =>
    f ? formatQueries(f.statementsPerRun) : null,
  );
  return (
    <span className={styles.queries}>
      <span className="visually-hidden">
        {`Queries per run: ${before ?? 'did not run'}, then ${after ?? 'did not run'}`}
      </span>
      <span aria-hidden="true">
        <span className={styles.secondary}>{before ?? '–'}</span>
        {' → '}
        <strong data-statements={work.statements}>{after ?? '–'}</strong>
      </span>
    </span>
  );
}

function Times({ work, longest, pair }: { work: ComparedWork; longest: number; pair: Pair }) {
  const whole = isWhole(work);
  const rows = [
    { version: pair.before, figures: work.before, last: false },
    { version: pair.after, figures: work.after, last: true },
  ];
  const share = (value: number) => ({ '--share': longest === 0 ? 0 : value / longest }) as CSSProperties;
  return (
    <span className={styles.times}>
      {rows.map(({ version, figures, last }) => {
        if (!figures) return null;
        const time = timeOf(figures, whole);
        const database = Math.min(figures.databaseMs, time);
        return (
          <span key={last ? 'after' : 'before'} className={styles.time}>
            <span className={styles.bar} data-part="database" style={share(database)} />
            {whole ? (
              <span className={styles.bar} data-part="application" style={share(time - database)} />
            ) : null}
            <span className="visually-hidden">{`${version}: `}</span>
            <span className={last ? styles.after : styles.secondary}>{formatWholeMs(time)}</span>
          </span>
        );
      })}
      <Held work={work} />
    </span>
  );
}

/** Usual time with a database connection; nothing when no run of either version kept one for long. */
function Held({ work }: { work: ComparedWork }) {
  const [before, after] = [work.before, work.after];
  if (before?.heldMedianMs == null && after?.heldMedianMs == null) return null;
  const text = [before, after].flatMap((f) => (f ? [formatHeld(f.heldMedianMs ?? 0)] : [])).join(' → ');
  return <span className={styles.caption}>{`With a connection: ${text}`}</span>;
}

function Verdict({ outcome: { label, tone, icon, detail } }: { outcome: Row['outcome'] }) {
  return (
    <span className={styles.verdict}>
      <Chip label={label} tone={tone} icon={icon} />
      {detail ? <span className={cx(styles.caption, styles.detail)}>{detail}</span> : null}
    </span>
  );
}
