import { useNavigate, Link } from 'react-router';
import type { EndpointTimes } from '@/shared/api';
import { cx } from '@/shared/lib/cx';
import { formatAgo, formatCount, formatDate, formatTimeWithSeconds } from '@/shared/lib/format';
import { L } from '@/shared/config/messages';
import { Chip, SortHeader, Table, tableStyles } from '@/shared/ui';
import {
  applicationOf,
  averageOf,
  hasBackground,
  ms,
  splitText,
  totalTime,
  type SortKey,
  type SortOrder,
} from './figures';
import { FoundLinks } from './Findings';
import styles from './LivePage.module.css';

/** Database and application time as one bar; 100 % is the longest mean of the list. */
export function SplitBar({ endpoint: e, max }: { endpoint: EndpointTimes; max: number }) {
  const means = { response: e.meanResponseMs ?? null, database: e.meanDatabaseMs };
  const width = (value: number) => `${(value / (max || 1)) * 100}%`;
  return (
    <span className={styles.split} title={splitText(means)}>
      <span data-part="database" style={{ width: width(means.database) }} />
      <span data-part="application" style={{ width: width(applicationOf(means)) }} />
      <span className="visually-hidden">{splitText(means)}</span>
    </span>
  );
}

function Average({ endpoint: e }: { endpoint: EndpointTimes }) {
  return (
    <span className={styles.average}>
      {e.meanResponseMs == null ? <span className={styles.secondary}>DB </span> : null}
      {ms(averageOf(e))}
    </span>
  );
}

/** How fresh the numbers are (ADR 0111); the exact time is in the tooltip. */
function LastRequest({ at }: { at: string | null | undefined }) {
  if (!at) return '–';
  return (
    <time dateTime={at} title={`${formatDate(at)}, ${formatTimeWithSeconds(at)}`}>
      {formatAgo(at)}
    </time>
  );
}

/** "3 failed", "New" and "SQL 2.4× longer" next to a name; nothing for most endpoints. */
function Marks({ endpoint: e }: { endpoint: EndpointTimes }) {
  if (!e.isNew && e.databaseGrowth == null && !e.failedRequests) return null;
  return (
    <span className={styles.marks}>
      {e.failedRequests ? (
        <span title={L.FAILED_HINT(formatCount(e.failedRequests), formatCount(e.requests))}>
          <Chip tone="danger" icon="triangle-alert" label={`${formatCount(e.failedRequests)} failed`} />
        </span>
      ) : null}
      {e.isNew ? (
        <span title={L.NEW_HINT}>
          <Chip tone="info" icon="sparkles" label="New" />
        </span>
      ) : null}
      {e.databaseGrowth == null ? null : (
        <span title={L.GROWTH_HINT}>
          <Chip tone="warning" icon="arrow-up" label={`SQL ${e.databaseGrowth.toFixed(1)}× longer`} />
        </span>
      )}
    </span>
  );
}

interface Props {
  projectId: number;
  endpoints: EndpointTimes[];
  selected: string | null;
  hrefFor: (endpoint: string | null) => string;
}

/** The list of the page: a click on a row opens the endpoint, a second one closes it. */
export function EndpointTable({
  projectId,
  endpoints,
  selected,
  hrefFor,
  sort,
  order,
  onSort,
}: Props & { sort: SortKey; order: SortOrder; onSort: (sort: SortKey) => void }) {
  const navigate = useNavigate();
  const max = Math.max(...endpoints.map(averageOf), 0);
  const header = (key: SortKey, label: string, align: 'left' | 'right') => (
    <SortHeader
      label={label}
      align={align}
      active={sort === key}
      direction={order}
      onSort={() => onSort(key)}
    />
  );
  return (
    <Table caption="Endpoints, sorted by the chosen column" className={styles.table}>
      <colgroup>
        <col className={styles.nameCol} />
        <col className={styles.requestsCol} />
        <col className={styles.lastCol} />
        <col className={styles.averageCol} />
        <col className={styles.p95Col} />
        <col className={styles.totalCol} />
        <col />
      </colgroup>
      <thead>
        <tr>
          <th scope="col">Endpoint</th>
          {header('requests', hasBackground(endpoints) ? 'Runs' : 'Requests', 'right')}
          {header('last', hasBackground(endpoints) ? 'Last run' : 'Last request', 'left')}
          {header('average', 'Average response', 'left')}
          {header('p95', 'p95', 'right')}
          {header('database', 'Total SQL', 'right')}
          <th scope="col">Problems</th>
        </tr>
      </thead>
      <tbody>
        {endpoints.map((e) => {
          const open = e.name === selected;
          return (
            <tr
              key={e.name}
              className={cx(tableStyles.clickable, open && styles.selected)}
              onClick={(event) => {
                if (!(event.target as HTMLElement).closest('a')) void navigate(hrefFor(open ? null : e.name));
              }}
            >
              <th scope="row">
                <Link
                  className={styles.name}
                  to={hrefFor(open ? null : e.name)}
                  data-endpoint={e.name}
                  aria-current={open ? 'true' : undefined}
                >
                  {e.name}
                </Link>
                <Marks endpoint={e} />
              </th>
              <td className={tableStyles.num}>{formatCount(e.requests)}</td>
              <td className={styles.last}>
                <LastRequest at={e.lastRequestAt} />
              </td>
              <td>
                <span className={styles.averageCell}>
                  <SplitBar endpoint={e} max={max} />
                  <Average endpoint={e} />
                </span>
              </td>
              <td className={tableStyles.num}>{e.p95ResponseMs == null ? '–' : ms(e.p95ResponseMs)}</td>
              <td className={tableStyles.num}>{totalTime(e.totalDatabaseMs)}</td>
              <td>
                <FoundLinks projectId={projectId} endpoint={e} />
              </td>
            </tr>
          );
        })}
      </tbody>
    </Table>
  );
}

/** The same list on phones: name, mean time, bar and findings in one block per endpoint. */
export function EndpointList({ projectId, endpoints, hrefFor }: Omit<Props, 'selected'>) {
  const max = Math.max(...endpoints.map(averageOf), 0);
  return (
    <ul className={styles.list} aria-label="Endpoints">
      {endpoints.map((e) => (
        <li key={e.name}>
          <Link className={styles.listHead} to={hrefFor(e.name)} data-endpoint={e.name}>
            <span className={styles.name}>{e.name}</span>
            <Average endpoint={e} />
          </Link>
          <Marks endpoint={e} />
          <SplitBar endpoint={e} max={max} />
          <FoundLinks projectId={projectId} endpoint={e} />
        </li>
      ))}
    </ul>
  );
}
