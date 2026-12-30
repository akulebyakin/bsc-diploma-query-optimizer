import type { ReactNode } from 'react';
import type { AnalyticsPeriod, AnalyticsSource } from '@/entities/project';
import type { EndpointAnalytics, EndpointTimes } from '@/shared/api';
import { formatQueries } from '@/shared/lib/format';
import { Icon } from '@/shared/ui';
import { applicationOf, ms } from './figures';
import { FindingLists } from './Findings';
import { ResponseChart } from './ResponseChart';
import { RunQueries } from './RunQueries';
import styles from './LivePage.module.css';

function Figure({ label, value }: { label: string; value: number | null | undefined }) {
  return (
    <div>
      <dt>{label}</dt>
      <dd>{value == null ? '–' : ms(value)}</dd>
    </div>
  );
}

/** Times of one endpoint, their course over the period, the queries of a run, and its problems and suggestions. */
export function EndpointDetails({
  projectId,
  endpoint: e,
  analytics,
  period,
  source,
}: {
  projectId: number;
  endpoint: EndpointTimes;
  /** The analytics of this endpoint alone; undefined while they load. */
  analytics: EndpointAnalytics | undefined;
  period: AnalyticsPeriod;
  source: AnalyticsSource;
}) {
  const means = { response: e.meanResponseMs ?? null, database: e.meanDatabaseMs };
  const share = means.response ? means.database / means.response : 1;
  const queries = formatQueries(e.queriesPerRequest);
  const sql = `${queries} ${queries === '1' ? 'query' : 'queries'}`;
  return (
    <>
      <div className={styles.answer}>
        <p>
          <b>{seconds(means.response ?? means.database)}</b> per request
        </p>
        <span className={styles.shareBar} aria-hidden="true">
          <span data-part="database" style={{ flex: means.database }} />
          <span data-part="application" style={{ flex: applicationOf(means) }} />
        </span>
        <p className={styles.where}>
          {share < 0.2 ? (
            <>
              <span className={styles.swatch} data-part="application" />
              <b>Almost all of it is your code, not SQL.</b>
              <span>{`SQL takes ${ms(means.database)}`}</span>
            </>
          ) : share > 0.6 ? (
            <>
              <span className={styles.swatch} data-part="database" />
              <b>Most of the time goes to SQL.</b>
              <span>{`${ms(means.database)}, ${sql}`}</span>
            </>
          ) : (
            <>
              <span className={styles.swatch} data-part="database" />
              <b>{`SQL takes ${ms(means.database)}`}</b>
              <span>{`${sql}; the rest is your code`}</span>
            </>
          )}
        </p>
      </div>
      <FindingLists projectId={projectId} endpoint={e} />
      <div className={styles.folds}>
        <Fold title="Queries" brief={`${queries} · ${ms(means.database)}`} open={share >= 0.2}>
          <RunQueries key={e.name} projectId={projectId} endpoint={e.name} period={period} source={source} />
        </Fold>
        <Fold title="Response time" brief={e.maxResponseMs == null ? '' : `slowest ${ms(e.maxResponseMs)}`}>
          {analytics ? (
            <ResponseChart
              data={analytics}
              label="Average response and p95 of this endpoint over the period"
              width={320}
              height={72}
            />
          ) : (
            <div className={styles.chartSpace} />
          )}
          <dl className={styles.figures}>
            <Figure label="Fastest" value={e.minResponseMs} />
            <Figure label="Average" value={e.meanResponseMs} />
            <Figure label="p95" value={e.p95ResponseMs} />
            <Figure label="Slowest" value={e.maxResponseMs} />
          </dl>
        </Fold>
      </div>
    </>
  );
}

const seconds = (v: number) => (v >= 1000 ? `${(v / 1000).toFixed(1)} s` : ms(v));

function Fold({
  title,
  brief,
  open,
  children,
}: {
  title: string;
  brief: string;
  open?: boolean;
  children: ReactNode;
}) {
  return (
    <details open={open}>
      <summary>
        <Icon name="chevron-right" />
        <b>{title}</b>
        <span>{brief}</span>
      </summary>
      <div>{children}</div>
    </details>
  );
}
