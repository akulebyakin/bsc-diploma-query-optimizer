import { Icon } from '@/shared/ui';
import styles from './TestProgress.module.css';

const STEPS = [
  'Starting a copy of the database',
  'Preparing it without and with the fix',
  'Running the queries',
  'Comparing the times',
];

/** PROTOTYPE: what the running test does right now, the same block on the problem and in the plan. */
export function TestProgress({ step = 3, run = 6, runs = 20, left = 'About 2 min left' }) {
  const percent = ((step - 1) / 4) * 100 + (run / runs) * 25;
  return (
    <div className={styles.box}>
      <div className={styles.head}>
        <Icon name="loader-circle" />
        <b>{`${STEPS[step - 1]}${step === 3 ? `, ${run} of ${runs}` : ''}`}</b>
        <span>{left}</span>
      </div>
      <div
        className={styles.bar}
        role="progressbar"
        aria-label="Test progress"
        aria-valuemin={0}
        aria-valuemax={100}
        aria-valuenow={percent}
      >
        {STEPS.map((s, i) => (
          <span key={s}>
            <i style={{ width: i + 1 < step ? '100%' : i + 1 === step ? `${(run / runs) * 100}%` : 0 }} />
          </span>
        ))}
      </div>
      <span className={styles.note}>{`Step ${step} of 4. You can leave this page.`}</span>
    </div>
  );
}
