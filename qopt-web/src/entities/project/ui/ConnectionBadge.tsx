import { Link } from 'react-router';
import type { ConnectionState } from '@/shared/api';
import { cx } from '@/shared/lib/cx';
import { CONNECTION } from '../model/connection';
import styles from './ConnectionBadge.module.css';

interface ConnectionBadgeProps {
  state: ConnectionState;
  /** Renders a pill that links to the Connection page. */
  to?: string;
  /** Only the dot, with the word as a tooltip: for lists where the name must stay the accessible name. */
  dotOnly?: boolean;
  className?: string;
}

/** Connection state as a dot and one word (ADR 0060), never colour alone. */
export function ConnectionBadge({ state, to, dotOnly, className }: ConnectionBadgeProps) {
  const look = CONNECTION[state];
  if (dotOnly)
    return (
      <span
        className={cx(styles.dot, styles[look.tone], className)}
        title={look.label}
        aria-hidden="true"
        data-connection={state}
      />
    );
  const content = (
    <>
      <span
        className={cx(styles.dot, styles[look.tone], state === 'LIVE' && styles.pulse)}
        aria-hidden="true"
      />
      {look.label}
    </>
  );
  return to ? (
    <Link
      to={to}
      className={cx(styles.badge, styles.pill, className)}
      aria-label={`Connection: ${look.label}`}
    >
      {content}
    </Link>
  ) : (
    <span className={cx(styles.badge, className)} data-connection={state}>
      {content}
    </span>
  );
}
