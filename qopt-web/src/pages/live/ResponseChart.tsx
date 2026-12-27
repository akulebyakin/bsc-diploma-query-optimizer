import type { EndpointAnalytics } from '@/shared/api';
import { formatDateTime } from '@/shared/lib/format';
import { applicationOf, chartPoints, ms, splitText } from './figures';
import styles from './LivePage.module.css';

const DAY_MS = 24 * 3600 * 1000;
const time = new Intl.DateTimeFormat('en-GB', { hour: '2-digit', minute: '2-digit' });
const day = new Intl.DateTimeFormat('en-GB', { day: 'numeric', month: 'short' });

export function Legend({ response }: { response: boolean }) {
  return (
    <span className={styles.legend}>
      <span>
        <span className={styles.swatch} data-part="database" />
        Database
      </span>
      {response ? (
        <span>
          <span className={styles.swatch} data-part="application" />
          Application
        </span>
      ) : null}
      {response ? (
        <span>
          <span className={styles.p95Swatch} />
          p95
        </span>
      ) : null}
    </span>
  );
}

/**
 * Mean response over the period as two stacked areas, time in the database and the rest above it, and the 95th
 * percentile as a dashed line on the same scale.
 */
export function ResponseChart({
  data,
  label,
  width,
  height,
}: {
  data: Pick<EndpointAnalytics, 'startAt' | 'endAt' | 'stepSeconds' | 'series'>;
  label: string;
  width: number;
  height: number;
}) {
  const measured = chartPoints(data);
  const only = measured[0];
  // one step with requests has no line of its own: it is drawn flat
  const points =
    only && measured.length === 1
      ? [
          { ...only, x: 0 },
          { ...only, x: 1 },
        ]
      : measured;
  const total = (p: (typeof points)[number]) => p.means.database + applicationOf(p.means);
  const top = Math.max(...points.map((p) => Math.max(total(p), p.p95 ?? 0)), 0) * 1.08 || 1;
  const x = (p: (typeof points)[number]) => (p.x * width).toFixed(1);
  const y = (value: number) => (height - 1 - (value / top) * (height - 2)).toFixed(1);
  const database = points.map((p) => `${x(p)} ${y(p.means.database)}`);
  const [left, right] = [points[0]?.x ?? 0, points[points.length - 1]?.x ?? 1].map((v) => v * width);
  const response = points.map((p) => `${x(p)} ${y(total(p))}`);
  const p95 = points.flatMap((p) => (p.p95 === null ? [] : [`${x(p)} ${y(p.p95)}`]));
  const from = new Date(data.startAt);
  const long = Date.parse(data.endAt) - from.getTime() >= DAY_MS;

  return (
    <div className={styles.chart}>
      <svg
        role="img"
        aria-label={label}
        viewBox={`0 0 ${width} ${height}`}
        preserveAspectRatio="none"
        style={{ height: `${height / 16}rem` }}
      >
        {points.length > 0 ? (
          <>
            <path
              className={styles.applicationArea}
              d={`M ${response.join(' L ')} L ${[...database].reverse().join(' L ')} Z`}
            />
            <path
              className={styles.databaseArea}
              d={`M ${left} ${height} L ${database.join(' L ')} L ${right} ${height} Z`}
            />
            <path className={styles.applicationLine} d={`M ${response.join(' L ')}`} />
            <path className={styles.databaseLine} d={`M ${database.join(' L ')}`} />
            {p95.length > 1 ? <path className={styles.p95Line} d={`M ${p95.join(' L ')}`} /> : null}
            {measured.map((p, i) => {
              const before = measured[i - 1];
              const after = measured[i + 1];
              const start = before ? ((before.x + p.x) / 2) * width : 0;
              const end = after ? ((p.x + after.x) / 2) * width : width;
              return (
                <rect key={p.point.startAt} x={start} width={end - start} height={height} fill="transparent">
                  <title>{`${formatDateTime(p.point.startAt)}: ${ms(p.means.response ?? p.means.database)}\n${splitText(p.means)}${p.p95 === null ? '' : `\np95 ${ms(p.p95)}`}`}</title>
                </rect>
              );
            })}
          </>
        ) : null}
      </svg>
      <div className={styles.axis} aria-hidden="true">
        <span>{(long ? day : time).format(from)}</span>
        <span>now</span>
      </div>
    </div>
  );
}
