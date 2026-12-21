import type { LiveIngestState, LiveStatus } from '@/entities/project';
import type { LiveIngestEndpoint, LiveIngestWindow } from '@/shared/api';
import { L } from '@/shared/config/messages';
import { formatCount, formatMs, formatTimeWithSeconds } from '@/shared/lib/format';
import { Banner, Card, Chip, InfoTip, Table, type ChipTone, type IconName } from '@/shared/ui';
import styles from './LiveIngestCard.module.css';

const statusChip: Record<LiveStatus, { label: string; tone: ChipTone; icon: IconName }> = {
  live: { label: 'Live', tone: 'success', icon: 'circle-check' },
  connecting: { label: 'Connecting', tone: 'neutral', icon: 'loader-circle' },
  unavailable: { label: 'Not live', tone: 'warning', icon: 'triangle-alert' },
};

const rate = (w: LiveIngestWindow) => `${w.statementsPerSecond.toFixed(2)}/s`;

function WindowRow({ label, window: w }: { label: string; window: LiveIngestWindow | undefined }) {
  return (
    <div className={styles.row}>
      <dt>{label}</dt>
      <dd className="tabular">
        {w ? (
          <>
            {formatCount(w.statements)} {w.statements === 1 ? 'statement' : 'statements'} in{' '}
            {formatCount(w.batches)} {w.batches === 1 ? 'batch' : 'batches'}{' '}
            <span className={styles.muted}>({rate(w)})</span>
          </>
        ) : (
          '-'
        )}
      </dd>
    </div>
  );
}

/** Statement time per endpoint over the five-minute window; the server sends at most five, slowest first. */
function EndpointTable({ endpoints }: { endpoints: readonly LiveIngestEndpoint[] }) {
  if (endpoints.length === 0) {
    return <p className={styles.muted}>{L.ENDPOINTS_EMPTY}</p>;
  }
  return (
    <Table caption={L.ENDPOINTS_TITLE} stack>
      <thead>
        <tr>
          <th scope="col">Endpoint</th>
          <th scope="col" className={styles.right}>
            Statements
          </th>
          <th scope="col" className={styles.right}>
            Requests
          </th>
          <th scope="col" className={styles.right}>
            Mean
          </th>
          <th scope="col" className={styles.right}>
            p95
          </th>
        </tr>
      </thead>
      <tbody>
        {endpoints.map((e) => (
          <tr key={e.name}>
            <th scope="row" data-label="Endpoint" className={styles.endpoint}>
              {e.name}
            </th>
            <td data-label="Statements" className={`tabular ${styles.right}`}>
              {formatCount(e.statements)}
            </td>
            <td data-label="Requests" className={`tabular ${styles.right}`}>
              {formatCount(e.requests)}
            </td>
            <td data-label="Mean" className={`tabular ${styles.right}`}>
              {formatMs(e.meanDurationMs)}
            </td>
            <td data-label="p95" className={`tabular ${styles.right}`}>
              {formatMs(e.p95DurationMs)}
            </td>
          </tr>
        ))}
      </tbody>
    </Table>
  );
}

/**
 * Live ingest telemetry of a project (SCR-04, docs/realtime/README.md): cumulative counts, one- and five-minute
 * windows and the statement time of the slowest endpoints, updated by Server-Sent Events without a reload. When the stream is down it says so; the figures then come
 * from a snapshot poll and show their time. The page owns the stream (`useLiveIngest`).
 */
export function LiveIngestCard({ live }: { live: LiveIngestState }) {
  const data = live.data;
  const chip = statusChip[live.status];

  return (
    <Card
      title="Live ingest"
      info={L.NOTE}
      actions={<Chip label={chip.label} tone={chip.tone} icon={chip.icon} />}
    >
      {live.status === 'unavailable' ? (
        <Banner tone="warning" title={L.UNAVAILABLE_TITLE}>
          {data && live.receivedAt
            ? L.UNAVAILABLE_SINCE(formatTimeWithSeconds(new Date(live.receivedAt).toISOString()))
            : L.UNAVAILABLE_NO_DATA}
        </Banner>
      ) : null}
      <dl className={styles.figures} aria-busy={live.status === 'connecting' && !data}>
        <div className={styles.row}>
          <dt>Statements received</dt>
          <dd className="tabular" data-testid="live-total-statements">
            {data ? formatCount(data.totalStatements) : '-'}
          </dd>
        </div>
        <div className={styles.row}>
          <dt>Batches</dt>
          <dd className="tabular">{data ? formatCount(data.totalBatches) : '-'}</dd>
        </div>
        <div className={styles.row}>
          <dt>Endpoints</dt>
          <dd className="tabular">{data ? formatCount(data.endpoints) : '-'}</dd>
        </div>
        <div className={styles.row}>
          <dt>Last batch</dt>
          <dd className="tabular">
            {data?.lastReceivedAt ? formatTimeWithSeconds(data.lastReceivedAt) : data ? 'none yet' : '-'}
          </dd>
        </div>
        <WindowRow label="Last minute" window={data?.lastMinute} />
        <WindowRow label="Last 5 minutes" window={data?.lastFiveMinutes} />
      </dl>
      {data ? (
        <section className={styles.endpoints} aria-labelledby="live-endpoints-title">
          <div className={styles.subtitleRow}>
            <h3 id="live-endpoints-title" className={styles.subtitle}>
              {L.ENDPOINTS_TITLE}
            </h3>
            {data.slowestEndpoints.length > 0 ? (
              <InfoTip label="About the slowest endpoints">{L.ENDPOINTS_HINT}</InfoTip>
            ) : null}
          </div>
          <EndpointTable endpoints={data.slowestEndpoints} />
        </section>
      ) : null}
    </Card>
  );
}
