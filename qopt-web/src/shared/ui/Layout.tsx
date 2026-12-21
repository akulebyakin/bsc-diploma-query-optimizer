import type { ReactNode } from 'react';
import { Link } from 'react-router';
import { cx } from '@/shared/lib/cx';
import { InfoTip } from './InfoTip';
import styles from './Layout.module.css';

export interface Crumb {
  label: string;
  to?: string;
}

interface PageHeaderProps {
  /** Omit when the page body renders its own h1 (SCR-06 full page). */
  title?: string;
  subtitle?: ReactNode;
  /** What the page is for, behind an "i" next to the title instead of a line of text under it. */
  info?: ReactNode;
  breadcrumbs?: Crumb[];
  actions?: ReactNode;
  /** Chips next to the title (verdict, status). */
  meta?: ReactNode;
}

/** Breadcrumbs, the one h1 of the page and the main action on the right (5.1). */
export function PageHeader({ title, subtitle, info, breadcrumbs, actions, meta }: PageHeaderProps) {
  return (
    <header className={styles.header}>
      <div className={styles.headerText}>
        {breadcrumbs?.length ? (
          <nav aria-label="Breadcrumb" className={styles.breadcrumbs}>
            <ol>
              {breadcrumbs.map((c, i) => (
                <li key={`${c.label}-${i}`}>
                  {c.to && i < breadcrumbs.length - 1 ? (
                    <Link to={c.to}>{c.label}</Link>
                  ) : (
                    <span aria-current="page">{c.label}</span>
                  )}
                </li>
              ))}
            </ol>
          </nav>
        ) : null}
        {title ? (
          <div className={styles.titleRow}>
            <h1 tabIndex={-1} data-page-title>
              {title}
            </h1>
            {info ? <InfoTip>{info}</InfoTip> : null}
            {meta}
          </div>
        ) : null}
        {subtitle ? <p className={styles.subtitle}>{subtitle}</p> : null}
      </div>
      {actions ? <div className={styles.actions}>{actions}</div> : null}
    </header>
  );
}

export function Card({
  title,
  children,
  className,
  actions,
  info,
}: {
  title?: string;
  children: ReactNode;
  className?: string;
  actions?: ReactNode;
  /** Explanation behind an "i" next to the card title. */
  info?: ReactNode;
}) {
  return (
    <section className={cx(styles.card, className)} aria-label={title}>
      {title ? (
        <div className={styles.cardHead}>
          <span className={styles.cardTitleRow}>
            <h2 className={styles.cardTitle}>{title}</h2>
            {info ? <InfoTip>{info}</InfoTip> : null}
          </span>
          {actions}
        </div>
      ) : null}
      {children}
    </section>
  );
}

interface EmptyStateProps {
  message: string;
  action?: ReactNode;
}

/** Reason + one next action (E-01 to E-08). */
export function EmptyState({ message, action }: EmptyStateProps) {
  return (
    <div className={styles.empty} role="status">
      <span className={styles.emptyIcon} aria-hidden="true">
        <svg
          width="20"
          height="20"
          viewBox="0 0 24 24"
          fill="none"
          stroke="currentColor"
          strokeWidth="1.5"
          strokeLinecap="round"
          strokeLinejoin="round"
        >
          <polyline points="22 12 16 12 14 15 10 15 8 12 2 12" />
          <path d="M5.45 5.11 2 12v6a2 2 0 0 0 2 2h16a2 2 0 0 0 2-2v-6l-3.45-6.89A2 2 0 0 0 16.76 4H7.24a2 2 0 0 0-1.79 1.11z" />
        </svg>
      </span>
      <p>{message}</p>
      {action}
    </div>
  );
}

/** Skeleton rows keep the layout while data load; shown after 300 ms, no fade (section 7). */
export function SkeletonRows({ rows = 5, label = 'Loading' }: { rows?: number; label?: string }) {
  return (
    <div className={styles.skeleton} role="status" aria-live="polite">
      <span className="visually-hidden">{label}</span>
      {Array.from({ length: rows }, (_, i) => (
        <div key={i} className={styles.skeletonRow} aria-hidden="true">
          <span className={styles.bone} style={{ width: '12%' }} />
          <span className={styles.bone} style={{ width: '46%' }} />
          <span className={styles.bone} style={{ width: '10%' }} />
          <span className={styles.bone} style={{ width: '16%' }} />
        </div>
      ))}
    </div>
  );
}

export function SkeletonBlock({ lines = 4, label = 'Loading' }: { lines?: number; label?: string }) {
  return (
    <div className={styles.skeletonBlock} role="status" aria-live="polite">
      <span className="visually-hidden">{label}</span>
      {Array.from({ length: lines }, (_, i) => (
        <span key={i} className={styles.bone} style={{ width: `${90 - i * 12}%` }} aria-hidden="true" />
      ))}
    </div>
  );
}

interface MetricRowProps {
  label: string;
  after: string;
  before?: string;
}

/** Label left, "after" value right in type.metric, "before" muted ("from 14.2 ms") (6.5). */
export function MetricRow({ label, after, before }: MetricRowProps) {
  return (
    <div className={styles.metric}>
      <dt>{label}</dt>
      <dd>
        <span className={styles.metricValue}>{after}</span>
        {before ? <span className={styles.metricBefore}>from {before}</span> : null}
      </dd>
    </div>
  );
}
