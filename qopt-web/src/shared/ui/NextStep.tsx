import type { ReactNode } from 'react';
import { cx } from '@/shared/lib/cx';
import { Icon } from './Icon';
import { InfoTip } from './InfoTip';
import styles from './NextStep.module.css';

/** Who acts now. The spinner is only for work of the site, so a person never waits for themselves. */
export type Turn = 'you' | 'site' | 'done';
const TURNS = {
  you: { label: 'Your turn', icon: 'circle-alert' },
  site: { label: 'Query Optimizer is working', icon: 'loader-circle' },
  done: { label: 'Done', icon: 'circle-check' },
} as const;

export function TurnTag({ turn }: { turn: Turn }) {
  return (
    <span className={styles.turn} data-turn={turn}>
      <Icon name={TURNS[turn].icon} />
      {TURNS[turn].label}
    </span>
  );
}

/** PROTOTYPE. The one thing to do next, the same block at the top of every page that has one. */
export function NextStep({
  label,
  turn,
  title,
  fact,
  note,
  children,
  className,
}: {
  label?: string;
  turn?: Turn;
  title: ReactNode;
  /** The number or the running state the step is about; always visible. */
  fact?: ReactNode;
  /** Explanation, behind an "i". */
  note?: ReactNode;
  children?: ReactNode;
  className?: string;
}) {
  return (
    <section className={cx(styles.next, className)} data-turn={turn} aria-label="Next step">
      <div className={styles.text}>
        {turn ? <TurnTag turn={turn} /> : label ? <span className={styles.turn}>{label}</span> : null}
        <div className={styles.title}>
          <h2>{title}</h2>
          {note ? <InfoTip>{note}</InfoTip> : null}
          {fact ? <span className={styles.fact}>{fact}</span> : null}
        </div>
      </div>
      {children ? <div className={styles.actions}>{children}</div> : null}
    </section>
  );
}
