import type { AnalyticsPeriod, AnalyticsSource } from '@/entities/project';
import type { EndpointAnalytics, EndpointTimes } from '@/shared/api';
import { formatQueries } from '@/shared/lib/format';
import { applicationOf, ms, totalTime } from './figures';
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
  const queries = formatQueries(e.queriesPerRequest);
  return (
    <>
      <dl className={styles.figures}>
        <Figure label="Fastest" value={e.minResponseMs} />
        <Figure label="Average" value={e.meanResponseMs} />
        <Figure label="p95" value={e.p95ResponseMs} />
        <Figure label="Slowest" value={e.maxResponseMs} />
      </dl>
      <div className={styles.shares}>
        <span className={styles.shareBar} aria-hidden="true">
          <span data-part="database" style={{ flex: means.database }} />
          <span data-part="application" style={{ flex: applicationOf(means) }} />
        </span>
        <span className={styles.shareText}>
          <span>
            <span className={styles.swatch} data-part="database" />
            {`Database ${ms(means.database)}, ${queries} ${queries === '1' ? 'query' : 'queries'}`}
          </span>
          {means.response === null ? (
            <span>Response not measured</span>
          ) : (
            <span>
              <span className={styles.swatch} data-part="application" />
              {`Application ${ms(applicationOf(means))}`}
            </span>
          )}
          <span>{`Database in total ${totalTime(e.totalDatabaseMs)}`}</span>
        </span>
      </div>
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
      <RunQueries key={e.name} projectId={projectId} endpoint={e.name} period={period} source={source} />
      <FindingLists projectId={projectId} endpoint={e} />
    </>
  );
}
