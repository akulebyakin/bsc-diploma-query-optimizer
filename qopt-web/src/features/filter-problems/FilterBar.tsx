import { useEffect, useRef, useState, type ReactNode } from 'react';
import {
  defaultProblemFilters,
  hasActiveFilters,
  problemTypes,
  problemTypeValues,
  type ProblemFilters,
} from '@/entities/problem';
import { Button, FilterSelect, Icon } from '@/shared/ui';
import styles from './FilterBar.module.css';

interface Props {
  filters: ProblemFilters;
  endpoints: string[];
  onChange: (patch: Partial<ProblemFilters>) => void;
  onClear: () => void;
  /** The status tabs, first in the row. */
  start?: ReactNode;
  /** Shown at the end of the row, e.g. "Explain the top problem" (ADR 0061). */
  end?: ReactNode;
}

const PERIODS = [
  { value: '24h', label: '24 hours' },
  { value: '7d', label: '7 days' },
  { value: '30d', label: '30 days' },
];

/**
 * SCR-05 filter bar in one row (ADR 0100): status tabs, search and "Filters", which opens Type, Period and Endpoints over
 * the page. A filter that is set has a chip beside the button; without room for chips the button shows their number.
 */
export function FilterBar({ filters, endpoints, onChange, onClear, start, end }: Props) {
  const [q, setQ] = useState(filters.q);
  const [open, setOpen] = useState(false);
  const menu = useRef<HTMLDivElement>(null);
  useEffect(() => setQ(filters.q), [filters.q]);
  // Search updates the address 250 ms after the last key, so every key press does not add work.
  useEffect(() => {
    if (q === filters.q) return undefined;
    const timer = window.setTimeout(() => onChange({ q }), 250);
    return () => window.clearTimeout(timer);
  }, [q, filters.q, onChange]);
  useEffect(() => {
    if (!open) return undefined;
    const outside = (e: Event) => {
      if (!menu.current?.contains(e.target as Node)) setOpen(false);
    };
    // Before the listeners of the page: Esc closes the filters first, the open problem stays (ADR 0100).
    const escape = (e: KeyboardEvent) => {
      if (e.key !== 'Escape') return;
      e.stopPropagation();
      setOpen(false);
      menu.current?.querySelector('button')?.focus();
    };
    document.addEventListener('pointerdown', outside);
    document.addEventListener('focusin', outside);
    document.addEventListener('keydown', escape, true);
    return () => {
      document.removeEventListener('pointerdown', outside);
      document.removeEventListener('focusin', outside);
      document.removeEventListener('keydown', escape, true);
    };
  }, [open]);

  const active = [
    ...filters.endpoint.map((e) => ({
      key: `endpoint ${e}`,
      label: e,
      reset: { endpoint: filters.endpoint.filter((other) => other !== e) },
    })),
    filters.type !== 'ALL'
      ? { key: 'type', label: problemTypes[filters.type].long, reset: { type: 'ALL' as const } }
      : null,
    filters.period !== defaultProblemFilters.period
      ? {
          key: 'period',
          label: PERIODS.find((p) => p.value === filters.period)?.label ?? '',
          reset: { period: defaultProblemFilters.period },
        }
      : null,
  ].filter((f) => f !== null);

  return (
    <div className={styles.bar} role="group" aria-label="Filters">
      {start}
      <label className={styles.search}>
        <Icon name="search" />
        <span className="visually-hidden">Search problems</span>
        <input type="search" placeholder="Search" value={q} onChange={(e) => setQ(e.target.value)} />
      </label>
      <div className={styles.menu} ref={menu}>
        <button
          type="button"
          className={styles.toggle}
          aria-expanded={open}
          aria-controls="problem-filters"
          onClick={() => setOpen((o) => !o)}
        >
          <Icon name="sliders-horizontal" />
          Filters
          {active.length ? (
            <span className={styles.count}>
              {active.length}
              <span className="visually-hidden"> set</span>
            </span>
          ) : null}
        </button>
        {open ? (
          <div id="problem-filters" className={styles.panel}>
            <FilterSelect
              label="Type"
              value={filters.type}
              options={[
                { value: 'ALL', label: 'All' },
                ...problemTypeValues.map((t) => ({ value: t, label: problemTypes[t].long })),
              ]}
              onChange={(type) => onChange({ type: type as ProblemFilters['type'] })}
            />
            <FilterSelect
              label="Period"
              value={filters.period}
              options={PERIODS}
              onChange={(period) => onChange({ period: period as ProblemFilters['period'] })}
            />
            {endpoints.length ? (
              <fieldset className={styles.endpoints}>
                <legend>Endpoints</legend>
                <div>
                  {endpoints.map((e) => (
                    <label key={e}>
                      <input
                        type="checkbox"
                        checked={filters.endpoint.includes(e)}
                        onChange={(event) =>
                          onChange({
                            endpoint: event.target.checked
                              ? [...filters.endpoint, e]
                              : filters.endpoint.filter((other) => other !== e),
                          })
                        }
                      />
                      <span>{e}</span>
                    </label>
                  ))}
                </div>
              </fieldset>
            ) : null}
            {hasActiveFilters(filters) ? (
              <Button variant="ghost" onClick={onClear}>
                Clear filters
              </Button>
            ) : null}
          </div>
        ) : null}
      </div>
      {active.length ? (
        <div className={styles.chips}>
          {active.map((f) => (
            <button
              key={f.key}
              type="button"
              className={styles.chip}
              aria-label={`Remove filter ${f.label}`}
              onClick={() => onChange(f.reset)}
            >
              <span>{f.label}</span>
              <Icon name="x" />
            </button>
          ))}
        </div>
      ) : null}
      {end ? <div className={styles.end}>{end}</div> : null}
    </div>
  );
}
