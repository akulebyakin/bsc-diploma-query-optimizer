import { useState, type CSSProperties, type ReactNode } from 'react';
import { cx } from '@/shared/lib/cx';
import { linePath } from './chart-path';
import styles from './charts.module.css';

/** A card with a label, an optional note on the right, a big number and a small chart (ADR 0061). */
export function StatTile({
  label,
  heading,
  aside,
  value,
  children,
  className,
  style,
}: {
  label: string;
  /** What the heading shows when it differs from the label, such as a shorter text on phones. */
  heading?: ReactNode;
  aside?: string;
  value?: ReactNode;
  children?: ReactNode;
  className?: string;
  style?: CSSProperties;
}) {
  return (
    <section className={cx(styles.tile, className)} aria-label={label} style={style}>
      <div className={styles.tileHead}>
        <h2>{heading ?? label}</h2>
        {aside ? <span className={styles.tileAside}>{aside}</span> : null}
      </div>
      {value !== undefined ? <div className={styles.value}>{value}</div> : null}
      {children}
    </section>
  );
}

export interface Segment {
  key: string;
  label: string;
  value: number;
  color: string;
}

/** One bar split by share, with a legend that repeats the numbers, so colour is not the only cue (D6). */
export function SegmentBar({
  segments,
  label,
  legend = true,
}: {
  segments: Segment[];
  label: string;
  legend?: boolean;
}) {
  const shown = segments.filter((s) => s.value > 0);
  return (
    <>
      <div
        className={styles.segments}
        role="img"
        aria-label={`${label}: ${shown.map((s) => `${s.label} ${s.value}`).join(', ')}`}
      >
        {shown.map((s) => (
          <span key={s.key} style={{ flex: s.value, background: s.color }} />
        ))}
      </div>
      {legend ? (
        <ul className={styles.legend} aria-hidden="true">
          {shown.map((s) => (
            <li key={s.key}>
              <span className={styles.swatch} style={{ background: s.color }} />
              {`${s.label} · ${s.value}`}
            </li>
          ))}
        </ul>
      ) : null}
    </>
  );
}

/** A filled bar for a value from 0 to 1; decorative, the number next to it carries the value. */
export function Meter({
  value,
  color,
  width = '6rem',
  thick = false,
  className,
}: {
  value: number;
  color: string;
  width?: string;
  thick?: boolean;
  className?: string;
}) {
  const pct = Math.max(0, Math.min(1, value)) * 100;
  return (
    <span
      className={cx(styles.meter, thick && styles.meterThick, className)}
      style={{ '--meter-width': width } as CSSProperties}
      aria-hidden="true"
    >
      <span style={{ width: `${pct}%`, background: color }} />
    </span>
  );
}

/** A small line of a series, e.g. calls per hour next to a count; decorative, the number carries the value. */
export function Sparkline({
  values,
  color,
  width = 72,
  height = 20,
  className,
}: {
  values: number[];
  color: string;
  width?: number;
  height?: number;
  className?: string;
}) {
  if (values.length < 2) return null;
  return (
    <svg
      className={cx(styles.sparkline, className)}
      width={width}
      height={height}
      viewBox={`0 0 ${width} ${height}`}
      aria-hidden="true"
    >
      <path
        d={linePath(values, width, height)}
        fill="none"
        stroke={color}
        strokeWidth="1.5"
        strokeLinejoin="round"
      />
    </svg>
  );
}

let gradientId = 0;

/** Area chart of a series over time with tick labels under it (ADR 0062); the label names what it shows. */
export function AreaChart({
  values,
  label,
  ticks,
  points,
  height = 64,
}: {
  values: number[];
  label: string;
  ticks?: string[];
  /** One text per value, such as "14:00 · 3,210": shown over the chart at the point under the mouse. */
  points?: string[];
  height?: number;
}) {
  const [id] = useState(() => `area-${(gradientId += 1)}`);
  const [hovered, setHovered] = useState<number | null>(null);
  const last = values.length - 1;
  const text = hovered === null ? undefined : points?.[hovered];
  const at = hovered === null || last < 1 ? 0 : hovered / last;
  const line = linePath(values, 400, height);
  return (
    <div className={styles.area}>
      {text ? (
        <span
          className={styles.point}
          style={{ left: `${at * 100}%`, height, '--shift': `${at * -100}%` } as CSSProperties}
          aria-hidden="true"
        >
          <span>{text}</span>
        </span>
      ) : null}
      <svg
        className={styles.areaSvg}
        viewBox={`0 0 400 ${height}`}
        preserveAspectRatio="none"
        style={{ height }}
        role="img"
        aria-label={label}
        onMouseMove={
          points && last > 0
            ? (e) => {
                const box = e.currentTarget.getBoundingClientRect();
                const share = (e.clientX - box.left) / box.width;
                setHovered(Math.max(0, Math.min(last, Math.round(share * last))));
              }
            : undefined
        }
        onMouseLeave={() => setHovered(null)}
      >
        <defs>
          <linearGradient id={id} x1="0" y1="0" x2="0" y2="1">
            <stop offset="0" stopColor="var(--color-action-primary)" stopOpacity="0.22" />
            <stop offset="1" stopColor="var(--color-action-primary)" stopOpacity="0" />
          </linearGradient>
        </defs>
        {line ? <path d={`${line} L400 ${height} L0 ${height} Z`} fill={`url(#${id})`} /> : null}
        {line ? (
          <path
            d={line}
            fill="none"
            stroke="var(--color-action-primary)"
            strokeWidth="2"
            strokeLinejoin="round"
            vectorEffect="non-scaling-stroke"
          />
        ) : null}
      </svg>
      {ticks ? (
        <div className={styles.ticks} aria-hidden="true">
          {ticks.map((t) => (
            <span key={t}>{t}</span>
          ))}
        </div>
      ) : null}
    </div>
  );
}

/**
 * Before and after on one line (a "dumbbell"): grey dot = before, coloured dot = after, the bar between them in
 * the colour of the result. Scale from 0 to `max`; the accessible name says both values.
 */
export function Dumbbell({
  before,
  after,
  max,
  color,
  label,
  className,
}: {
  before: number;
  after: number;
  max: number;
  color: string;
  label: string;
  className?: string;
}) {
  const at = (v: number) => `${Math.max(0, Math.min(1, v / (max || 1))) * 100}%`;
  const left = Math.min(before, after);
  const right = Math.max(before, after);
  return (
    <span className={cx(styles.dumbbell, className)} role="img" aria-label={label}>
      <span className={styles.dumbbellTrack} />
      <span
        className={styles.dumbbellBar}
        style={{
          left: at(left),
          width: `calc(${at(right)} - ${at(left)})`,
          background: `linear-gradient(90deg, ${color}, var(--color-chart-other))`,
        }}
      />
      <span className={styles.dumbbellDot} style={{ left: at(after), background: color, color }} />
      <span className={cx(styles.dumbbellDot, styles.dumbbellBefore)} style={{ left: at(before) }} />
    </span>
  );
}
