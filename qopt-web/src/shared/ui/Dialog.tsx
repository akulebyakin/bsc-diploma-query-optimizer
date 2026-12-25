import { useEffect, useId, useRef, type ReactNode } from 'react';
import { cx } from '@/shared/lib/cx';
import styles from './Dialog.module.css';

interface DialogProps {
  open: boolean;
  title: string;
  /** Esc, the close button and "Cancel" call this; the dialog decides whether it may close (C-01). */
  onClose: () => void;
  children: ReactNode;
  footer?: ReactNode;
  size?: 'default' | 'wide';
  /**
   * A sheet of a fixed height at the bottom of the window. The children draw the whole sheet, with the visible title
   * and the close button; `title` only names the dialog.
   */
  sheet?: boolean;
}

/**
 * Modal dialog on the native <dialog> element: the browser keeps focus inside and makes the page inert.
 * Focus returns to the element that opened it (6.5). Danger actions are never focused by default.
 */
export function Dialog({ open, title, onClose, children, footer, size = 'default', sheet }: DialogProps) {
  const ref = useRef<HTMLDialogElement>(null);
  const titleId = useId();
  const returnTo = useRef<Element | null>(null);

  useEffect(() => {
    const dialog = ref.current;
    if (!dialog) return;
    if (open && !dialog.open) {
      returnTo.current = document.activeElement;
      if (typeof dialog.showModal === 'function') dialog.showModal();
      else dialog.setAttribute('open', '');
    } else if (!open && dialog.open) {
      if (typeof dialog.close === 'function') dialog.close();
      else dialog.removeAttribute('open');
      if (returnTo.current instanceof HTMLElement) returnTo.current.focus();
    }
  }, [open]);

  return (
    <dialog
      ref={ref}
      className={cx(styles.dialog, size === 'wide' && styles.wide, sheet && styles.sheet)}
      aria-labelledby={sheet ? undefined : titleId}
      aria-label={sheet ? title : undefined}
      onKeyDown={(event) => {
        // Handled here (not only by the native cancel event) so every browser and jsdom behave the same.
        if (event.key === 'Escape') {
          event.preventDefault();
          event.stopPropagation();
          onClose();
        }
      }}
      onCancel={(event) => {
        event.preventDefault();
        onClose();
      }}
    >
      {open && sheet ? children : null}
      {open && !sheet ? (
        <div className={styles.inner}>
          <h2 id={titleId} className={styles.title}>
            {title}
          </h2>
          <div className={styles.body}>{children}</div>
          {footer ? <div className={styles.footer}>{footer}</div> : null}
        </div>
      ) : null}
    </dialog>
  );
}
