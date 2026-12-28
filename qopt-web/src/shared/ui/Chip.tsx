import { cx } from '@/shared/lib/cx';
import styles from './Chip.module.css';
import { Icon, type IconName } from './Icon';

export type ChipTone =
  'neutral' | 'success' | 'danger' | 'warning' | 'info' | 'nplusone' | 'fullscan' | 'connection';

interface ChipProps {
  label: string;
  tone: ChipTone;
  icon: IconName;
  className?: string;
}

/** One chip for type, status, verdict and verification status (6.6): text + icon + colour, never colour alone. */
export function Chip({ label, tone, icon, className }: ChipProps) {
  return (
    <span className={cx(styles.chip, styles[tone], className)}>
      <Icon name={icon} />
      {label}
    </span>
  );
}
