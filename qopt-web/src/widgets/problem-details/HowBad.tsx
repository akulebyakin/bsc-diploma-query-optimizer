import type { CSSProperties, ReactNode } from 'react';
import { problemTypes } from '@/entities/problem';
import type { ProblemDetail } from '@/shared/api';
import { describeShare, formatCount, formatMs, formatQueries } from '@/shared/lib/format';
import { describeStatement } from '@/shared/lib/statement';
import { toneColor } from '@/shared/ui';
import { Bar } from './Bar';
import { factNumber, statementNoun, timePerRequest } from './model';
import { RequestStrip } from './RequestStrip';
import { Section } from './Section';
import styles from './ProblemDetails.module.css';

const at = (share: number) => `${Math.max(0, Math.min(1, share)) * 100}%`;

/** Queries of one request on one line: what is normal, what is usual here and the largest seen. */
function QueryScale({ median, max, threshold }: { median: number; max: number; threshold: number | null }) {
  const end = Math.max(median, max) / (max > median ? 0.96 : 0.88);
  const usual = median / end;
  const normal = threshold === null ? 0 : Math.min(threshold, median) / end;
  const label = [
    `Usually ${formatQueries(median)} queries per request`,
    max > median ? `, at most ${formatCount(max)}` : '',
    threshold === null ? '' : `; up to ${formatCount(threshold)} is normal`,
  ].join('');
  return (
    <div className={styles.scale} role="img" aria-label={label}>
      <span className={styles.scaleTrack}>
        <span className={styles.scaleNormal} style={{ width: at(normal) }} />
        <span className={styles.scaleOver} style={{ width: at(usual - normal) }} />
      </span>
      <span className={styles.scaleUsual} style={{ left: at(usual) }} />
      {max > median ? <span className={styles.scaleMax} style={{ left: at(max / end) }} /> : null}
      <span
        className={styles.scaleUsualLabel}
        style={usual > 0.3 ? { right: at(1 - usual) } : { left: at(usual) }}
      >
        {`${formatQueries(median)} usually`}
      </span>
      {threshold === null ? null : (
        <span className={styles.scaleNormalLabel}>{`up to ${formatCount(threshold)} is normal`}</span>
      )}
      {max > median ? <span className={styles.scaleMaxLabel}>{`${formatCount(max)} at most`}</span> : null}
    </div>
  );
}

/** Two bars to compare: what happens now and what would be enough. */
function Compare({ rows, color }: { rows: { label: string; value: number }[]; color: string }) {
  const max = Math.max(...rows.map((r) => r.value));
  return (
    <dl className={styles.compareRows}>
      {rows.map((r, i) => (
        <div key={r.label}>
          <dt>{r.label}</dt>
          <dd>
            <Bar value={r.value / max} color={i === 0 ? color : 'var(--color-success-strong)'} />
            <b>{formatCount(Math.round(r.value))}</b>
          </dd>
        </div>
      ))}
    </dl>
  );
}

/** "Half of the database time, 49 of 96 ms": the share of the endpoint's time and what it means per request. */
function ShareLine({ p, color }: { p: ProblemDetail; color: string }) {
  if (p.shareOfTime === null || p.shareOfTime <= 0) return null;
  const own = timePerRequest(p);
  return (
    <div className={styles.shareLine} style={{ '--bar-height': '0.875rem' } as CSSProperties}>
      <Bar value={p.shareOfTime} color={color} />
      <span>
        <b>{describeShare(p.shareOfTime)}</b> of the database time
        {own === null || own >= 1000
          ? null
          : `, ${formatMs(own).replace(' ms', '')} of ${formatMs(own / p.shareOfTime)}`}
      </span>
    </div>
  );
}

/** Enough round trips when a batch or an id block holds this many rows, the size the advice names. */
const BLOCK = 50;

function picture(p: ProblemDetail, color: string): { content: ReactNode; info?: string } {
  const n = p.measure?.value ?? null;
  switch (p.type) {
    case 'CHATTY_REQUEST': {
      const median = factNumber(p, 'statements_median') ?? n;
      if (median === null) return { content: null };
      return {
        content: (
          <QueryScale
            median={median}
            max={factNumber(p, 'statements_max') ?? median}
            threshold={factNumber(p, 'threshold')}
          />
        ),
        info: 'Every query is a separate trip to the database.',
      };
    }
    case 'N_PLUS_ONE': {
      const sequence = p.nPlusOne?.sequence ?? [];
      return {
        content:
          sequence.length > 0 ? (
            <RequestStrip
              sequence={sequence}
              name={[`same ${statementNoun(p)}`, describeStatement(p.query).table].filter(Boolean).join(', ')}
            />
          ) : null,
        info: 'Each bar is one query of a request, in the order they ran. The query runs once per row instead of once for all rows.',
      };
    }
    case 'REPEATED_QUERY':
      return n === null
        ? { content: null }
        : {
            content: (
              <Compare
                color={color}
                rows={[
                  { label: 'Runs now', value: n },
                  { label: 'Enough', value: 1 },
                ]}
              />
            ),
            info: 'The same query with the same values runs again in one request and returns the same rows.',
          };
    case 'WRITE_ONE_BY_ONE':
    case 'SEQUENCE_PER_ROW':
      return n === null
        ? { content: null }
        : {
            content: (
              <Compare
                color={color}
                rows={[
                  { label: 'Trips now', value: n },
                  { label: 'Enough', value: Math.ceil(n / BLOCK) },
                ]}
              />
            ),
            info:
              p.type === 'WRITE_ONE_BY_ONE'
                ? `Every row is a separate trip to the database. A batch sends up to ${BLOCK} rows in one trip.`
                : `Every new id is a separate trip to the database. One trip can reserve ${BLOCK} ids.`,
          };
    case 'FULL_SCAN':
      return p.fullScan
        ? {
            content: (
              <Compare
                color={color}
                rows={[
                  { label: 'Rows read', value: p.fullScan.tableRows },
                  { label: 'Rows needed', value: p.fullScan.planRows },
                ]}
              />
            ),
            info: 'Without an index the database reads the whole table to find the rows. Both numbers are estimates of the database.',
          }
        : { content: null };
    default:
      return { content: null };
  }
}

/** "How bad is it": the number of the headline as a picture, then the share of the database time (ADR 0081). */
export function HowBad({ problem: p, level }: { problem: ProblemDetail; level: 2 | 3 }) {
  const color =
    p.type === 'N_PLUS_ONE' ? 'var(--color-chart-repeated)' : toneColor(problemTypes[p.type].tone);
  const { content, info } = picture(p, color);
  // The share of a chatty request is always the whole endpoint, so it says nothing.
  const share = p.type !== 'CHATTY_REQUEST' && p.shareOfTime !== null && p.shareOfTime > 0;
  if (!content && !share) return null;
  return (
    <Section title="How bad is it" info={info} level={level}>
      {content}
      {share ? <ShareLine p={p} color={color} /> : null}
    </Section>
  );
}
