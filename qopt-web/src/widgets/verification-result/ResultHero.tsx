import { verdicts } from '@/entities/suggestion';
import type { Measurement, VerificationResult } from '@/shared/api';
import { cx } from '@/shared/lib/cx';
import { formatCount, formatMs } from '@/shared/lib/format';
import { Icon, InfoTip } from '@/shared/ui';
import { headline } from './headline';
import styles from './ResultHero.module.css';

/** Vertical place of a run's dot in steps from the middle; it only keeps close values apart and carries no data. */
const LANES = [0, -2, 1, -1, 2, 0, -2, 1, -1, 2];

function Bar({
  label,
  medianMs,
  runs,
  max,
  after = false,
}: {
  label: string;
  medianMs: number;
  runs: Measurement[];
  max: number;
  after?: boolean;
}) {
  const at = (ms: number) => `${(ms / max) * 100}%`;
  return (
    <div className={cx(styles.bar, after && styles.after)}>
      <span className={styles.barLabel}>{label}</span>
      <div className={styles.track} aria-hidden="true">
        <span className={styles.fill} style={{ width: at(medianMs) }} />
        {runs.map((m, i) => (
          <span
            key={m.sequenceNo}
            className={styles.dot}
            style={{ left: at(m.durationMs), top: `${50 + (LANES[i % LANES.length] ?? 0) * 14}%` }}
          />
        ))}
        <span className={styles.median} style={{ left: at(medianMs) }} />
      </div>
      <span className={styles.barValue}>{formatMs(medianMs)}</span>
    </div>
  );
}

/**
 * The answer of SCR-09 (ADR 0069): the verdict, how much faster with its 95% range, and the runs before and after as two
 * bars to the median with one dot per run. The verdict's colour marks only the "after" bar; the text states every value.
 */
export function ResultHero({ result: r }: { result: VerificationResult }) {
  const v = verdicts[r.verdict];
  const { title, note } = headline(r);
  const faster = r.verdict === 'IMPROVES';
  const before = r.measurements.filter((m) => m.variant === 'BEFORE');
  const after = r.measurements.filter((m) => m.variant === 'AFTER');
  const max =
    1.05 * Math.max(r.before.medianMs, r.after.medianMs, ...r.measurements.map((m) => m.durationMs));
  return (
    <section className={cx(styles.hero, styles[v.tone])} aria-label="Summary">
      <div className={styles.answer}>
        <span className={styles.verdict}>
          <Icon name={v.icon} />
          {v.label}
        </span>
        <div className={styles.headRow}>
          <p className={styles.headline}>{title}</p>
          <InfoTip>
            {faster ? `${note}. ` : null}Tested on a copy, the production database was not touched.{' '}
            {v.sentence} The speedup compares the geometric means of {r.verification.repetitions} +{' '}
            {r.verification.repetitions} runs; the times are per request, and each run repeats the request{' '}
            {formatCount(r.conditions.requestsPerRun)} times. The true value lies in the 95% range with high
            probability. Less than 5% faster or slower counts as no meaningful effect.
          </InfoTip>
        </div>
        {faster ? null : <span className={styles.note}>{note}</span>}
        {r.saving ? (
          <div className={styles.note}>
            <span>
              Saves about {formatMs(r.saving.savedMs)} of {formatMs(r.saving.databaseMs)} SQL time per{' '}
              {r.saving.unit.toLowerCase()}
            </span>
            <InfoTip>
              Estimate for {r.saving.endpoint}: its recorded time in this query, shortened by the measured
              speedup.
            </InfoTip>
          </div>
        ) : null}
      </div>
      <div
        className={styles.bars}
        role="group"
        aria-label={`Time per request. ${before.length} runs before the change, median ${formatMs(r.before.medianMs)}; ${after.length} runs after, median ${formatMs(r.after.medianMs)}. Every run is under Numbers, Measured runs.`}
      >
        <Bar label="Before" medianMs={r.before.medianMs} runs={before} max={max} />
        <Bar label="After" medianMs={r.after.medianMs} runs={after} max={max} after />
      </div>
    </section>
  );
}
