import { Link } from 'react-router';
import { cx } from '@/shared/lib/cx';
import { Icon } from '@/shared/ui';
import styles from './FixPath.module.css';

/** The one way of a problem: the same four steps on the problem and in the plan. A test is advised, not required (ADR 0110). */
const PATH = ['Choose a fix', 'Test (advised)', 'Change the code', 'Check live'] as const;

/** `now` 1-4 is the current step, 5 = fixed. */
export function FixPath({
  now,
  to,
  counts,
  noTest,
  names = PATH,
  label = 'From the problem to the fix',
}: {
  now: number;
  to?: (string | undefined)[];
  counts?: (number | undefined)[];
  /** The fix has no test on a copy: the step is never shown as done. */
  noTest?: boolean;
  /** Another process with the same look: connecting an application or GitHub. */
  names?: readonly string[];
  label?: string;
}) {
  return (
    <ol className={styles.path} aria-label={label}>
      {names.map((name, i) => {
        const step = i + 1;
        const done = counts ? false : step < now;
        const current = counts ? Boolean(counts[i]) : step === now;
        const skipped = noTest === true && i === 1;
        const body = (
          <>
            <span className={styles.dot}>
              {skipped ? <Icon name="minus" /> : done ? <Icon name="check" /> : step}
            </span>
            <span className={styles.name}>{skipped ? 'No test' : name}</span>
            {!counts && step > now && !skipped ? (
              <span className="visually-hidden">, not done yet</span>
            ) : null}
            {counts?.[i] ? <b className={styles.count}>{counts[i]}</b> : null}
          </>
        );
        const link = to?.[i];
        return (
          <li
            key={name}
            className={cx(
              done && !skipped && styles.done,
              current && styles.now,
              !counts && step > now && styles.later,
            )}
            aria-current={!counts && current ? 'step' : undefined}
          >
            {link ? link.startsWith('#') ? <a href={link}>{body}</a> : <Link to={link}>{body}</Link> : body}
          </li>
        );
      })}
    </ol>
  );
}
