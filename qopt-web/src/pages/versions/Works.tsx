import type { CSSProperties } from 'react';
import type { ComparedWork, VersionComparison } from '@/shared/api';
import { formatQueries, formatWholeMs } from '@/shared/lib/format';
import { Chip, Table } from '@/shared/ui';
import { outcomeOf, workOf } from './comparison';
import styles from './VersionsPage.module.css';

type Figures = NonNullable<ComparedWork['before']>;

const sides = (work: ComparedWork) => [work.before, work.after].filter((f): f is Figures => f !== undefined);
/** Whole times are compared only when every version that ran the work measured them. */
const isWhole = (work: ComparedWork) => sides(work).every((f) => f.responseMs != null);
const timeOf = (figures: Figures, whole: boolean) =>
  whole ? (figures.responseMs ?? figures.databaseMs) : figures.databaseMs;
const longestOf = (works: readonly ComparedWork[]) =>
  Math.max(...works.flatMap((w) => sides(w).map((f) => timeOf(f, isWhole(w)))), 0);
const captionOf = ({ before, after }: VersionComparison) => `Work of ${before.version} and ${after.version}`;

export function Legend({ works }: { works: readonly ComparedWork[] }) {
  return (
    <p className={styles.legend}>
      <span>
        <span className={styles.swatch} data-part="database" />
        Database
      </span>
      {works.some(isWhole) ? (
        <span>
          <span className={styles.swatch} data-part="application" />
          Application
        </span>
      ) : null}
    </p>
  );
}

export function WorkTable({ comparison }: { comparison: VersionComparison }) {
  const longest = longestOf(comparison.works);
  return (
    <Table caption={captionOf(comparison)} className={styles.table}>
      <colgroup>
        <col className={styles.nameCol} />
        <col className={styles.queriesCol} />
        <col className={styles.timeCol} />
        <col />
      </colgroup>
      <thead>
        <tr>
          <th scope="col">Work</th>
          <th scope="col">Queries</th>
          <th scope="col">Time per run</th>
          <th scope="col">Verdict</th>
        </tr>
      </thead>
      <tbody>
        {comparison.works.map((work) => (
          <tr key={work.name}>
            <th scope="row">
              <Name work={work} />
            </th>
            <td>
              <Queries work={work} />
            </td>
            <td>
              <Times work={work} longest={longest} comparison={comparison} />
            </td>
            <td>
              <Verdict work={work} comparison={comparison} />
            </td>
          </tr>
        ))}
      </tbody>
    </Table>
  );
}

/** Phone: one card per work. */
export function WorkList({ comparison }: { comparison: VersionComparison }) {
  const longest = longestOf(comparison.works);
  return (
    <ul className={styles.list} aria-label={captionOf(comparison)}>
      {comparison.works.map((work) => (
        <li key={work.name} className={styles.item}>
          <Name work={work} />
          <div className={styles.itemFigures}>
            <Times work={work} longest={longest} comparison={comparison} />
            <div className={styles.itemQueries}>
              <span className={styles.caption} aria-hidden="true">
                Queries
              </span>
              <Queries work={work} />
            </div>
          </div>
          <Verdict work={work} comparison={comparison} />
        </li>
      ))}
    </ul>
  );
}

function Name({ work }: { work: ComparedWork }) {
  const { name, kind } = workOf(work.name);
  return (
    <span className={styles.name}>
      <span>{name}</span>
      <span className={styles.caption}>{kind}</span>
    </span>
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

function Times({
  work,
  longest,
  comparison,
}: {
  work: ComparedWork;
  longest: number;
  comparison: VersionComparison;
}) {
  const whole = isWhole(work);
  const rows = [
    { version: comparison.before.version, figures: work.before, last: false },
    { version: comparison.after.version, figures: work.after, last: true },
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
    </span>
  );
}

function Verdict({ work, comparison }: { work: ComparedWork; comparison: VersionComparison }) {
  const { label, tone, icon, detail } = outcomeOf(work, comparison);
  return (
    <span className={styles.verdict}>
      <Chip label={label} tone={tone} icon={icon} />
      {detail ? <span className={styles.caption}>{detail}</span> : null}
    </span>
  );
}
