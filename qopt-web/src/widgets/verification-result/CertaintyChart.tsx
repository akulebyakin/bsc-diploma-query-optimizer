import { memo, useEffect, useRef, useState } from 'react';
import { Icon } from '@/shared/ui';
import styles from './VerificationResult.module.css';

interface Props {
  ratio: number;
  ciLower: number;
  ciUpper: number;
  neutralLower: number;
  neutralUpper: number;
  runs: number;
  baselineCv: number;
  cvLimit: number;
}

/** Widest drawing; on a narrow card the drawing takes the card's width so its text keeps its size (ADR 0014). */
const MAX_W = 760;
const MIN_W = 280;
const H = 120;
const PAD = 16;
const AXIS_Y = 92;

/**
 * "How certain the result is" (SCR-09): the ratio after / before with its 95% range, against the shaded band
 * "No meaningful effect" (0.95-1.05, ADR 0006). The marks follow the "after" style; the text states every number.
 */
export const CertaintyChart = memo(function CertaintyChart(p: Props) {
  const [open, setOpen] = useState(false);
  const box = useRef<HTMLDivElement>(null);
  const [W, setW] = useState(MAX_W);
  useEffect(() => {
    const el = box.current;
    if (!el) return undefined;
    const fit = () => {
      const width = el.getBoundingClientRect().width;
      if (width > 0) setW(Math.round(Math.min(MAX_W, Math.max(MIN_W, width))));
    };
    fit();
    const observer = new ResizeObserver(fit);
    observer.observe(el);
    return () => observer.disconnect();
  }, []);
  const max = Math.max(1.6, Math.ceil((p.ciUpper + 0.1) * 5) / 5);
  const x = (v: number) => PAD + (v / max) * (W - 2 * PAD);
  const step = W < 480 ? 0.4 : 0.2;
  const ticks = Array.from(
    { length: Math.floor(max / step + 1e-9) + 1 },
    (_, i) => Math.round(i * step * 10) / 10,
  );
  const fmt = (v: number) => v.toFixed(2);
  const labelLeft = x(p.ratio) < W - 220;
  // The band's label goes right of the band, or left of it when a narrow drawing has no room there.
  const bandLabelRight = x(p.neutralUpper) + 150 < W;
  const narrow = W < 480;
  const cvOk = p.baselineCv <= p.cvLimit;
  return (
    <figure className={styles.chart}>
      <figcaption className={styles.chartTitle}>How certain the result is</figcaption>
      <div ref={box} className={styles.certaintyBox}>
        <svg
          className={styles.certainty}
          viewBox={`0 0 ${W} ${H}`}
          role="img"
          aria-label={`Ratio after to before ${fmt(p.ratio)}, 95% range ${fmt(p.ciLower)} to ${fmt(p.ciUpper)}. The band "No meaningful effect" is ${p.neutralLower} to ${p.neutralUpper}.`}
        >
          <rect
            x={x(p.neutralLower)}
            y={20}
            width={x(p.neutralUpper) - x(p.neutralLower)}
            height={AXIS_Y - 20}
            className={styles.band}
          />
          <text
            x={bandLabelRight ? x(p.neutralUpper) + 6 : x(p.neutralLower) - 6}
            y={30}
            textAnchor={bandLabelRight ? 'start' : 'end'}
            className={styles.axisText}
          >
            No meaningful effect
          </text>
          <line x1={PAD} x2={W - PAD} y1={AXIS_Y} y2={AXIS_Y} className={styles.axis} />
          {ticks.map((t) => (
            <text key={t} x={x(t)} y={AXIS_Y + 18} textAnchor="middle" className={styles.axisText}>
              {t.toFixed(1)}
            </text>
          ))}
          <line x1={x(p.ciLower)} x2={x(p.ciUpper)} y1={56} y2={56} className={styles.interval} />
          <line x1={x(p.ciLower)} x2={x(p.ciLower)} y1={50} y2={62} className={styles.interval} />
          <line x1={x(p.ciUpper)} x2={x(p.ciUpper)} y1={50} y2={62} className={styles.interval} />
          <path
            d={`M ${x(p.ratio)} 50 L ${x(p.ratio) + 6} 56 L ${x(p.ratio)} 62 L ${x(p.ratio) - 6} 56 Z`}
            className={styles.markAfter}
          />
          <text
            x={labelLeft ? x(p.ciUpper) + 12 : x(p.ciLower) - 12}
            y={52}
            textAnchor={labelLeft ? 'start' : 'end'}
            className={styles.ratioText}
          >
            {fmt(p.ratio)}
          </text>
          <text
            x={labelLeft ? x(p.ciUpper) + 12 : x(p.ciLower) - 12}
            y={68}
            textAnchor={labelLeft ? 'start' : 'end'}
            className={styles.axisText}
          >
            {narrow
              ? `95%: ${fmt(p.ciLower)}–${fmt(p.ciUpper)}`
              : `95% range ${fmt(p.ciLower)} to ${fmt(p.ciUpper)}`}
          </text>
        </svg>
      </div>
      <p className={styles.axisCaption}>Duration after / before (lower is faster)</p>
      <ul className={styles.checks}>
        <li>
          <Icon name="check" />
          {p.runs} + {p.runs} runs
        </li>
        <li>
          <Icon name={cvOk ? 'check' : 'triangle-alert'} />
          Baseline variation {Math.round(p.baselineCv * 100)}% (limit {Math.round(p.cvLimit * 100)}%)
        </li>
      </ul>
      <button
        type="button"
        className={styles.linkButton}
        aria-expanded={open}
        onClick={() => setOpen((v) => !v)}
      >
        What does this mean?
        <Icon name="chevron-down" />
      </button>
      {open ? (
        <p className={styles.explain}>
          A ratio below 1 means the change is faster: 0.5 is twice as fast. The 95% range shows where the true
          ratio lies with high probability. When the whole range is outside the grey band, the change is more
          than 5% faster or slower, and the verdict is certain.
        </p>
      ) : null}
    </figure>
  );
});
