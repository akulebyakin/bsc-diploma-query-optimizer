import { forwardRef, type ButtonHTMLAttributes, type ReactNode } from 'react';
import { Link, type LinkProps } from 'react-router';
import { cx } from '@/shared/lib/cx';
import styles from './Button.module.css';
import { Icon, type IconName } from './Icon';

export type ButtonVariant = 'primary' | 'secondary' | 'success' | 'danger' | 'reject' | 'ghost';

interface CommonProps {
  variant?: ButtonVariant;
  size?: 'default' | 'large';
  icon?: IconName;
  block?: boolean;
  children?: ReactNode;
}

export interface ButtonProps extends CommonProps, ButtonHTMLAttributes<HTMLButtonElement> {
  /** Spinner, label kept, disabled until the response (prevents double submit, section 7). */
  loading?: boolean;
}

function classes({ variant = 'secondary', size = 'default', block }: CommonProps, extra?: string) {
  return cx(styles.button, styles[variant], size === 'large' && styles.large, block && styles.block, extra);
}

const leads = (variant?: ButtonVariant) =>
  variant === 'primary' || variant === 'success' || variant === 'danger';

export const Button = forwardRef<HTMLButtonElement, ButtonProps>(function Button(
  { variant, size, icon, block, loading = false, disabled, className, children, type = 'button', ...rest },
  ref,
) {
  return (
    <button
      ref={ref}
      type={type}
      className={classes({ variant, size, block }, className)}
      disabled={disabled === true || loading}
      aria-busy={loading || undefined}
      data-action={leads(variant) ? '' : undefined}
      {...rest}
    >
      {loading ? <Icon name="loader-circle" /> : icon ? <Icon name={icon} /> : null}
      {children}
    </button>
  );
});

/** A link that looks like a button (navigation, not an action). */
export function ButtonLink({
  variant,
  size,
  icon,
  block,
  className,
  children,
  ...rest
}: CommonProps & LinkProps) {
  return (
    <Link
      className={classes({ variant, size, block }, className)}
      data-action={leads(variant) ? '' : undefined}
      {...rest}
    >
      {icon ? <Icon name={icon} /> : null}
      {children}
    </Link>
  );
}

interface IconButtonProps extends ButtonHTMLAttributes<HTMLButtonElement> {
  icon: IconName;
  /** Accessible name; also shown as the tooltip. */
  label: string;
}

export function IconButton({ icon, label, className, type = 'button', ...rest }: IconButtonProps) {
  return (
    <button
      type={type}
      className={cx(styles.button, styles.ghost, styles.iconOnly, className)}
      aria-label={label}
      title={label}
      {...rest}
    >
      <Icon name={icon} />
    </button>
  );
}
