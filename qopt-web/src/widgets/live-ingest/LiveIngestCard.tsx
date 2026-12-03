import type { LiveIngestState, LiveStatus } from '@/entities/project';
import type { LiveIngestWindow } from '@/shared/api';
import { L } from '@/shared/config/messages';
import { formatCount, formatTimeWithSeconds } from '@/shared/lib/format';
import { Banner, Card, Chip, type ChipTone, type IconName } from '@/shared/ui';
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

/**
 * Live ingest telemetry of a project (SCR-04, docs/realtime/README.md): cumulative counts and one- and five-minute
 * windows, updated by Server-Sent Events without a reload. When the stream is down it says so; the figures then come
 * from a snapshot poll and show their time. The page owns the stream (`useLiveIngest`).
 */
export function LiveIngestCard({ live }: { live: LiveIngestState }) {
  const data = live.data;
  const chip = statusChip[live.status];

  return (
    <Card title="Live ingest" actions={<Chip label={chip.label} tone={chip.tone} icon={chip.icon} />}>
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
      <p className={styles.note}>{L.NOTE}</p>
    </Card>
  );
}
