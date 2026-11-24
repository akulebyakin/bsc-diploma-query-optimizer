import { forwardRef, type ReactNode } from 'react';
import { cx } from '@/shared/lib/cx';
import styles from './Banner.module.css';
import { Icon, type IconName } from './Icon';

export type Tone = 'info' | 'success' | 'warning' | 'error';

const icons: Record<Tone, IconName> = {
  info: 'info',
  success: 'circle-check',
  warning: 'triangle-alert',
  error: 'circle-alert',
};

interface BannerProps {
  tone: Tone;
  title?: string;
  children: ReactNode;
  action?: ReactNode;
  className?: string;
}

/** One banner with four tones (6.6). Errors are announced with role="alert", others politely. */
export const Banner = forwardRef<HTMLDivElement, BannerProps>(function Banner(
  { tone, title, children, action, className },
  ref,
) {
  return (
    <div
      ref={ref}
      tabIndex={-1}
      role={tone === 'error' ? 'alert' : 'status'}
      className={cx(styles.banner, styles[tone], className)}
    >
      <Icon name={icons[tone]} className={styles.icon} />
      <div className={styles.body}>
        {title ? <p className={styles.title}>{title}</p> : null}
        <div>{children}</div>
      </div>
      {action ? <div className={styles.action}>{action}</div> : null}
    </div>
  );
});
