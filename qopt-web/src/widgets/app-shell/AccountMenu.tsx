import { useCallback, useEffect, useId, useRef, useState } from 'react';
import { roleNames, useCurrentUser, useSignOut } from '@/entities/session';
import { startTour } from '@/features/product-tour';
import { ThemeSwitch } from '@/features/switch-theme';
import { useEscape } from '@/shared/lib/use-escape';
import { paths } from '@/shared/config/routes';
import { cx } from '@/shared/lib/cx';
import { Button, ButtonLink } from '@/shared/ui';
import styles from './AccountMenu.module.css';

/** Account menu: name, roles, theme, "Profile" (ADR 0056), "Display settings" (SCR-16), the tour (ADR 0057), "Sign out" (3.4). */
interface AccountMenuProps {
  /** "up" at the bottom of the sidebar, "down" in the top bar of phones. */
  placement?: 'up' | 'down';
  /** Avatar only (top bar); the name and roles are in the accessible name. */
  compact?: boolean;
}

export function AccountMenu({ placement = 'up', compact = false }: AccountMenuProps) {
  const user = useCurrentUser();
  const signOut = useSignOut();
  const [open, setOpen] = useState(false);
  const panelId = useId();
  const root = useRef<HTMLDivElement>(null);
  const button = useRef<HTMLButtonElement>(null);

  useEffect(() => {
    if (!open) return undefined;
    const onDown = (e: MouseEvent) => {
      if (!root.current?.contains(e.target as Node)) setOpen(false);
    };
    document.addEventListener('mousedown', onDown);
    return () => document.removeEventListener('mousedown', onDown);
  }, [open]);

  useEscape(
    open,
    useCallback(() => {
      setOpen(false);
      button.current?.focus();
    }, []),
  );

  if (!user) return null;
  const initials = user.displayName.replace(/[^A-Z]/g, '').slice(0, 2);
  const roles = user.roles.map((r) => roleNames[r]).join(', ');

  return (
    <div
      ref={root}
      data-tour="account"
      className={cx(styles.account, compact && styles.compact, placement === 'down' && styles.down)}
    >
      {open ? (
        <div id={panelId} className={styles.panel}>
          <ThemeSwitch />
          <ButtonLink to={paths.profile} icon="user" variant="ghost" onClick={() => setOpen(false)}>
            Profile
          </ButtonLink>
          <ButtonLink
            to={paths.displaySettings}
            icon="sliders-horizontal"
            variant="ghost"
            onClick={() => setOpen(false)}
          >
            Display settings
          </ButtonLink>
          <Button
            icon="circle-help"
            variant="ghost"
            onClick={() => {
              setOpen(false);
              startTour();
            }}
          >
            Take the tour
          </Button>
          <Button icon="log-out" block loading={signOut.isPending} onClick={() => signOut.mutate()}>
            Sign out
          </Button>
        </div>
      ) : null}
      <button
        ref={button}
        type="button"
        className={styles.trigger}
        aria-expanded={open}
        aria-controls={panelId}
        onClick={() => setOpen((v) => !v)}
      >
        <span className="visually-hidden">Account menu: </span>
        <span className={styles.avatar} aria-hidden="true">
          {initials}
        </span>
        <span className={styles.who}>
          <strong>{user.displayName}</strong>
          <small>{roles}</small>
        </span>
      </button>
    </div>
  );
}
