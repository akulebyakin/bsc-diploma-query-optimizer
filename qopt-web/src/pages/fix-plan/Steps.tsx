import { cx } from '@/shared/lib/cx';
import { Icon } from '@/shared/ui';
import styles from './FixPlanPage.module.css';

const STEPS = [
  { title: 'Test', who: 'Query Optimizer' },
  { title: 'Accept', who: 'Tech lead' },
  { title: 'Change code', who: 'You or Claude Code' },
  { title: 'Check live', who: 'Query Optimizer' },
];

/** The way of a fix into the code and who does each step. */
export function Steps({ current }: { current: number }) {
  return (
    <ol className={styles.steps} aria-label="Steps">
      {STEPS.map((s, i) => {
        const done = i + 1 < current;
        return (
          <li
            key={s.title}
            className={cx(styles.step, done && styles.stepDone, i + 1 === current && styles.stepNow)}
            aria-current={i + 1 === current ? 'step' : undefined}
          >
            <b>
              {done ? <Icon name="check" label="Done" /> : null}
              {s.title}
            </b>
            <span>{s.who}</span>
          </li>
        );
      })}
    </ol>
  );
}
