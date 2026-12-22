import { useId, useRef, type KeyboardEvent, type ReactNode } from 'react';
import { useSearchParams } from 'react-router';
import { useDevice } from '@/shared/lib/device';
import { Icon } from '@/shared/ui';
import styles from './VerificationResult.module.css';

export interface EvidenceSection {
  id: string;
  title: string;
  content: ReactNode;
}

const PARAM = 'show';

/**
 * Evidence behind the answer (ADR 0069): tabs on tablet and desktop, sections that open in place on a phone. The open
 * one is in the URL (`?show=plans`), so a link can point at it; an unknown value falls back to the start state.
 */
export function EvidenceSections({ sections }: { sections: EvidenceSection[] }) {
  const [params, setParams] = useSearchParams();
  const { widthClass } = useDevice();
  const base = useId();
  const list = useRef<HTMLDivElement>(null);
  const wanted = sections.find((s) => s.id === params.get(PARAM));

  function show(id: string | null) {
    setParams(
      (old) => {
        const next = new URLSearchParams(old);
        if (id) next.set(PARAM, id);
        else next.delete(PARAM);
        return next;
      },
      { replace: true, preventScrollReset: true },
    );
  }

  if (widthClass === 'mobile' || widthClass === 'watch') {
    return (
      <div className={styles.evidence} role="group" aria-label="Evidence">
        {sections.map((s) => {
          const open = s === wanted;
          return (
            <div key={s.id} className={styles.section}>
              <h2 className={styles.sectionTitle}>
                <button
                  type="button"
                  aria-expanded={open}
                  aria-controls={open ? `${base}-${s.id}` : undefined}
                  onClick={() => show(open ? null : s.id)}
                >
                  {s.title}
                  <Icon name="chevron-down" />
                </button>
              </h2>
              {open ? (
                <div id={`${base}-${s.id}`} className={styles.panel}>
                  {s.content}
                </div>
              ) : null}
            </div>
          );
        })}
      </div>
    );
  }

  const current = wanted ?? sections[0];
  if (!current) return null;

  function onKeyDown(event: KeyboardEvent<HTMLButtonElement>) {
    const index = sections.findIndex((s) => s === current);
    const target = {
      ArrowRight: (index + 1) % sections.length,
      ArrowLeft: (index - 1 + sections.length) % sections.length,
      Home: 0,
      End: sections.length - 1,
    }[event.key];
    const next = target === undefined ? undefined : sections[target];
    if (target === undefined || !next) return;
    event.preventDefault();
    show(next.id);
    list.current?.querySelectorAll<HTMLButtonElement>('[role="tab"]')[target]?.focus();
  }

  return (
    <section className={styles.evidence} aria-label="Evidence">
      <div ref={list} role="tablist" aria-label="Evidence" className={styles.tabs}>
        {sections.map((s) => (
          <button
            key={s.id}
            type="button"
            role="tab"
            id={`${base}-tab-${s.id}`}
            aria-selected={s === current}
            aria-controls={s === current ? `${base}-${s.id}` : undefined}
            tabIndex={s === current ? 0 : -1}
            className={styles.tab}
            onClick={() => show(s.id)}
            onKeyDown={onKeyDown}
          >
            {s.title}
          </button>
        ))}
      </div>
      <div
        id={`${base}-${current.id}`}
        role="tabpanel"
        aria-labelledby={`${base}-tab-${current.id}`}
        className={styles.panel}
      >
        {current.content}
      </div>
    </section>
  );
}
