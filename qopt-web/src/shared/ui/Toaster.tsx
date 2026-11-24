import { useEffect, useRef, useState } from 'react';
import { cx } from '@/shared/lib/cx';
import { Icon } from './Icon';
import { useToastStore, type Toast } from './toast-store';
import styles from './Toaster.module.css';

const LIFETIME_MS = 6000;

function ToastItem({ toast }: { toast: Toast }) {
  const dismiss = useToastStore((s) => s.dismiss);
  const [paused, setPaused] = useState(false);
  const remaining = useRef(LIFETIME_MS);

  useEffect(() => {
    if (paused) return undefined;
    const started = Date.now();
    const timer = window.setTimeout(() => dismiss(toast.id), remaining.current);
    return () => {
      window.clearTimeout(timer);
      remaining.current -= Date.now() - started;
    };
  }, [paused, dismiss, toast.id]);

  return (
    <li
      className={cx(styles.toast, styles[toast.tone])}
      onMouseEnter={() => setPaused(true)}
      onMouseLeave={() => setPaused(false)}
      onFocus={() => setPaused(true)}
      onBlur={() => setPaused(false)}
    >
      <Icon name={toast.tone === 'success' ? 'circle-check' : 'circle-alert'} />
      <span className={styles.message}>{toast.message}</span>
      <button
        type="button"
        className={styles.close}
        aria-label="Close message"
        onClick={() => dismiss(toast.id)}
      >
        <Icon name="x" />
      </button>
    </li>
  );
}

/** Toasts: 6 s, pause on hover and focus, can be closed (6.5). Announced politely; errors stay in place too. */
export function Toaster() {
  const toasts = useToastStore((s) => s.toasts);
  return (
    <div className={styles.region} aria-live="polite" aria-relevant="additions">
      <ul className={styles.list}>
        {toasts.map((t) => (
          <ToastItem key={t.id} toast={t} />
        ))}
      </ul>
    </div>
  );
}
