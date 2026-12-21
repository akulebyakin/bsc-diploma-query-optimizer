import type { CSSProperties, ReactNode } from 'react';
import { cx } from '@/shared/lib/cx';
import styles from './charts.module.css';

/** A card with a label, an optional note on the right, a big number and a small chart (ADR 0061). */
export function StatTile({
  label,
  aside,
  value,
  children,
  className,
  style,
}: {
  label: string;
  aside?: string;
  value?: ReactNode;
  children?: ReactNode;
  className?: string;
  style?: CSSProperties;
}) {
  return (
    <section className={cx(styles.tile, className)} aria-label={label} style={style}>
      <div className={styles.tileHead}>
        <h2>{label}</h2>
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
