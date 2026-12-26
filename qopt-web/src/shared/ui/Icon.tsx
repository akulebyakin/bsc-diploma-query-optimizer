import { env } from '@/shared/config/env';
import { cx } from '@/shared/lib/cx';
import styles from './Icon.module.css';

export type IconName =
  | 'check'
  | 'x'
  | 'circle-alert'
  | 'triangle-alert'
  | 'info'
  | 'circle-check'
  | 'circle-x'
  | 'chevron-down'
  | 'chevron-right'
  | 'lightbulb'
  | 'sparkles'
  | 'flask-conical'
  | 'sliders-horizontal'
  | 'user'
  | 'users'
  | 'log-out'
  | 'loader-circle'
  | 'inbox'
  | 'search'
  | 'shield-check'
  | 'copy'
  | 'database'
  | 'repeat'
  | 'table'
  | 'circle'
  | 'circle-minus'
  | 'external-link'
  | 'arrow-down'
  | 'arrow-up-down'
  | 'equal'
  | 'arrow-up'
  | 'circle-help'
  | 'minus'
  | 'plus'
  | 'sun'
  | 'moon'
  | 'monitor'
  | 'menu'
  | 'folder'
  | 'panel-left-open'
  | 'panel-left-close'
  | 'mic'
  | 'file-chart-column'
  | 'list-checks'
  | 'chevron-left'
  | 'history'
  | 'list'
  | 'square-pen'
  | 'thumbs-down'
  | 'thumbs-up'
  | 'square-split-horizontal'
  | 'clock'
  | 'upload';

interface IconProps {
  name: IconName;
  size?: 16 | 20 | 28;
  className?: string;
  /** Icons are decorative by default; pass a label only when the icon is the only content. */
  label?: string;
}

/** Lucide icons (ISC licence) from one cached sprite file. */
export function Icon({ name, size = 16, className, label }: IconProps) {
  return (
    <svg
      className={cx(
        styles.icon,
        size === 20 && styles.large,
        size === 28 && styles.extraLarge,
        name === 'loader-circle' && styles.spin,
        className,
      )}
      aria-hidden={label ? undefined : true}
      role={label ? 'img' : undefined}
      aria-label={label}
      focusable="false"
    >
      <use href={`${env.basePath}icons/sprite.svg#${name}`} />
    </svg>
  );
}
