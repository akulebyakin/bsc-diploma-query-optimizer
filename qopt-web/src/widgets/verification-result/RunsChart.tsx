import { memo, useMemo } from 'react';
import {
  CartesianGrid,
  ReferenceLine,
  ResponsiveContainer,
  Scatter,
  ScatterChart,
  XAxis,
  YAxis,
} from 'recharts';
import type { Measurement } from '@/shared/api';
import styles from './VerificationResult.module.css';

interface Props {
  measurements: Measurement[];
  medianBefore: number;
  medianAfter: number;
}

const ROW = { BEFORE: 1, AFTER: 0 } as const;

/**
 * Duration of each run (SCR-09, Figma frame 29:4442): one row per variant, one mark per run on a shared millisecond
 * axis, a vertical tick at the median. Before = grey circles, after = green diamonds, so shape carries the meaning
 * as well as colour. The runs table under "Measured runs" is the text alternative. Not animated (6.7).
 */
export const RunsChart = memo(function RunsChart({ measurements, medianBefore, medianAfter }: Props) {
  const [before, after] = useMemo(() => {
    const b: { ms: number; row: number }[] = [];
    const a: { ms: number; row: number }[] = [];
    measurements.forEach((m, i) => {
      // A small fixed vertical offset per run keeps overlapping marks visible; it carries no data.
      const offset = ((i % 5) - 2) * 0.05;
      (m.variant === 'BEFORE' ? b : a).push({ ms: m.durationMs, row: ROW[m.variant] + offset });
    });
    return [b, a];
  }, [measurements]);
  const runs = before.length;

  return (
    <figure className={styles.chart}>
      <figcaption className={styles.chartTitle}>Duration of each run</figcaption>
      <div
        className={styles.plot}
        role="img"
        aria-label={`${runs} runs before the change, median ${medianBefore} ms; ${runs} runs after, median ${medianAfter} ms. The table of runs is under Measured runs.`}
      >
        {/* The marks are described by the label above and the runs table; Recharts' own nodes are hidden. */}
        <div aria-hidden="true">
          <ResponsiveContainer width="100%" height={150}>
            <ScatterChart margin={{ top: 8, right: 16, bottom: 0, left: 0 }}>
              <CartesianGrid horizontal={false} stroke="var(--color-border-default)" />
              <XAxis
                type="number"
                dataKey="ms"
                domain={[0, 'auto']}
                unit=" ms"
                tick={{ fill: 'var(--color-text-secondary)', fontSize: 12 }}
                stroke="var(--color-border-default)"
                tickLine={false}
              />
              <YAxis
                type="number"
                dataKey="row"
                domain={[-0.5, 1.5]}
                ticks={[0, 1]}
                tickFormatter={(v: number) => (v === 1 ? 'Before' : 'After')}
                width={56}
                tick={{ fill: 'var(--color-text-secondary)', fontSize: 12 }}
                axisLine={false}
                tickLine={false}
              />
              <Scatter
                data={before}
                shape="circle"
                fill="var(--color-border-control)"
                isAnimationActive={false}
              />
              <Scatter
                data={after}
                shape="diamond"
                fill="var(--color-success-strong)"
                isAnimationActive={false}
              />
              <ReferenceLine
                segment={[
                  { x: medianBefore, y: 0.72 },
                  { x: medianBefore, y: 1.28 },
                ]}
                stroke="var(--color-text-primary)"
                strokeWidth={2}
              />
              <ReferenceLine
                segment={[
                  { x: medianAfter, y: -0.28 },
                  { x: medianAfter, y: 0.28 },
                ]}
                stroke="var(--color-text-primary)"
                strokeWidth={2}
              />
            </ScatterChart>
          </ResponsiveContainer>
        </div>
      </div>
      <div className={styles.legend} aria-hidden="true">
        <span>
          <svg width="10" height="10">
            <circle cx="5" cy="5" r="4" className={styles.markBefore} />
          </svg>
          Run before
        </span>
        <span>
          <svg width="10" height="10">
            <path d="M5 0 L10 5 L5 10 L0 5 Z" className={styles.markAfter} />
          </svg>
          Run after
        </span>
        <span>
          <svg width="4" height="12">
            <rect width="2" height="12" x="1" className={styles.markMedian} />
          </svg>
          Median
        </span>
      </div>
    </figure>
  );
});
