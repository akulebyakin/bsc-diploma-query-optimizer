import { useEffect, useId, useRef, useState, type ReactNode } from 'react';
import { cx } from '@/shared/lib/cx';
import { Icon } from './Icon';
import styles from './InfoTip.module.css';

interface InfoTipProps {
  /**
   * Accessible name of the button. The default does not repeat the label or title it stands next to, so a search
   * for that field or button by its name still finds one element.
   */
  label?: string;
  children: ReactNode;
  /** Side the note grows from; by default it opens towards the wider part of the window. */
  align?: 'auto' | 'start' | 'end';
  className?: string;
}

/**
 * An "i" button that shows a short explanation on click or tap; Escape, a second click or a click outside closes
 * it. Explanations the page can do without live here instead of under every field (less text on screen).
 */
export function InfoTip({ label = 'More information', children, align = 'auto', className }: InfoTipProps) {
  const [open, setOpen] = useState(false);
  const [toEnd, setToEnd] = useState(align === 'end');
  const id = useId();
  const root = useRef<HTMLSpanElement>(null);
  const button = useRef<HTMLButtonElement>(null);

  useEffect(() => {
    if (!open) return undefined;
    const onPointer = (e: PointerEvent) => {
      if (!root.current?.contains(e.target as Node)) setOpen(false);
    };
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        e.stopPropagation();
        setOpen(false);
        button.current?.focus();
      }
    };
    document.addEventListener('pointerdown', onPointer);
    document.addEventListener('keydown', onKey, true);
    return () => {
      document.removeEventListener('pointerdown', onPointer);
      document.removeEventListener('keydown', onKey, true);
    };
  }, [open]);

  return (
    <span ref={root} className={cx(styles.root, className)}>
      <button
        ref={button}
        type="button"
        className={styles.button}
        aria-label={label}
        aria-expanded={open}
        aria-controls={open ? id : undefined}
        onClick={() => {
          if (!open && align === 'auto' && button.current) {
            const box = button.current.getBoundingClientRect();
            setToEnd(box.left > window.innerWidth / 2);
          }
          setOpen((v) => !v);
        }}
      >
        <Icon name="info" />
      </button>
      {open ? (
        <span id={id} role="note" className={cx(styles.note, toEnd && styles.end)}>
          {children}
        </span>
      ) : null}
    </span>
  );
}
