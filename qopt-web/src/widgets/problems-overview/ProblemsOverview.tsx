import { useMemo } from 'react';
import { Link } from 'react-router';
import { problemTypes } from '@/entities/problem';
import { useSuggestions, verdicts } from '@/entities/suggestion';
import type { ProblemSummary, ProblemType } from '@/shared/api';
import { paths } from '@/shared/config/routes';
import { formatCount } from '@/shared/lib/format';
import { AreaChart, Meter, SegmentBar, StatTile, toneColor, type Segment } from '@/shared/ui';
import { pointsOf, sumSeries, ticksOf } from './series';
import styles from './ProblemsOverview.module.css';

interface Props {
  projectId: number;
  /** Problems of the period, before the filters of the list. */
  items: ProblemSummary[];
  /** The period of the list; the queries chart has one point per hour (24 h) or per day. */
  period?: '24h' | '7d' | '30d';
}

const PERIOD_TEXT = { '24h': '24 h', '7d': '7 days', '30d': '30 days' } as const;

/** The period of Live that the queries chart opens; Live has no 30 days, so it shows all time (ADR 0100). */
const LIVE_PERIOD = { '24h': '24h', '7d': '7d', '30d': null } as const;

/** Open problems of the period by type, largest first; each type in the colour of its chip. */
function byType(items: ProblemSummary[]): Segment[] {
  const counts = new Map<ProblemType, number>();
  for (const p of items) if (p.status === 'OPEN') counts.set(p.type, (counts.get(p.type) ?? 0) + 1);
  return [...counts.entries()]
    .sort((a, b) => b[1] - a[1])
    .map(([type, value]) => ({
      key: type,
      label: problemTypes[type].label,
      value,
      color: toneColor(problemTypes[type].tone),
    }));
}

/** SCR-05 overview (ADR 0061): open problems by type and the speedups of tested fixes, above the list. */
export function ProblemsOverview({ projectId, items, period = '24h' }: Props) {
  const types = useMemo(() => byType(items), [items]);
  const series = useMemo(() => sumSeries(items), [items]);
  const queries = series.reduce((a, b) => a + b, 0);
  const open = types.reduce((n, t) => n + t.value, 0);
  const suggestions = useSuggestions(projectId);
  const tested = useMemo(
    () =>
      (suggestions.data ?? [])
        .flatMap((s) =>
          s.verdict && s.speedup && s.lastVerificationId
            ? [{ ...s, verdict: s.verdict, speedup: s.speedup, resultId: s.lastVerificationId }]
            : [],
        )
        .sort((a, b) => b.speedup - a.speedup)
        .slice(0, 3),
    [suggestions.data],
  );
  const top = Math.max(1, ...tested.map((s) => s.speedup));

  return (
    <div className={styles.overview}>
      <div className={styles.tiles}>
        <StatTile
          label="Open problems"
          heading={<Short full="Open problems" short="Open" />}
          aside="by type"
          value={open}
          className={styles.open}
        >
          {open > 0 ? <SegmentBar segments={types} label="Open problems by type" /> : null}
        </StatTile>
        <StatTile
          label="Problem queries"
          heading={<Short full="Problem queries" short="Queries" />}
          aside={PERIOD_TEXT[period]}
          className={styles.queries}
        >
          <Link
            to={
              LIVE_PERIOD[period]
                ? `${paths.live(projectId)}?period=${LIVE_PERIOD[period]}`
                : paths.live(projectId)
            }
            className={styles.queriesBody}
          >
            <span className={styles.queriesValue}>{formatCount(queries)}</span>
            <AreaChart
              values={series}
              label={`Problem queries per ${period === '24h' ? 'hour' : 'day'}, last ${PERIOD_TEXT[period]}`}
              ticks={ticksOf(period)}
              points={pointsOf(series, period)}
            />
            <span className="visually-hidden">Open Live</span>
          </Link>
        </StatTile>
        <StatTile label="Verified fixes" aside="speedup" className={styles.verified}>
          {tested.length === 0 ? (
            <p className={styles.none}>None tested yet</p>
          ) : (
            <ul className={styles.fixes}>
              {tested.map((s) => {
                const tone = verdicts[s.verdict].tone;
                const speedup = `${s.speedup.toFixed(1)}×`;
                return (
                  <li key={s.id}>
                    <Link to={paths.verification(projectId, s.resultId)} className={styles.fix}>
                      <span className={styles.fixName}>{s.title}</span>
                      <Meter value={s.speedup / top} color={toneColor(tone)} width="100%" thick />
                      <span className={styles.fixValue} style={{ color: `var(--color-${tone}-text)` }}>
                        {speedup}
                      </span>
                      <span className="visually-hidden">{` faster, ${verdicts[s.verdict].label}`}</span>
                    </Link>
                  </li>
                );
              })}
            </ul>
          )}
        </StatTile>
      </div>
    </div>
  );
}

/** A heading that shortens on phones, as in the mockup "phone Problems" (ADR 0061). */
function Short({ full, short }: { full: string; short: string }) {
  return (
    <>
      <span className={styles.full}>{full}</span>
      <span className={styles.short}>{short}</span>
    </>
  );
}
