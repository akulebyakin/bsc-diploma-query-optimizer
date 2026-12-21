import { useEffect, useState, type ReactNode } from 'react';
import { hasActiveFilters, problemTypes, problemTypeValues, type ProblemFilters } from '@/entities/problem';
import { Button, FilterSelect, Icon } from '@/shared/ui';
import styles from './FilterBar.module.css';

interface Props {
  filters: ProblemFilters;
  endpoints: string[];
  onChange: (patch: Partial<ProblemFilters>) => void;
  onClear: () => void;
  /** Shown at the end of the row, e.g. "Explain the top problem" (ADR 0061). */
  end?: ReactNode;
}

/**
 * SCR-05 filter bar: search, Endpoint, Type, Period, and "Clear filters" when any is set. Status sits in the page
 * header (StatusTabs). On a narrow bar the selects form one row that scrolls sideways.
 */
export function FilterBar({ filters, endpoints, onChange, onClear, end }: Props) {
  const [q, setQ] = useState(filters.q);
  useEffect(() => setQ(filters.q), [filters.q]);
  // Search updates the address 250 ms after the last key, so every key press does not add work.
  useEffect(() => {
    if (q === filters.q) return undefined;
    const timer = window.setTimeout(() => onChange({ q }), 250);
    return () => window.clearTimeout(timer);
  }, [q, filters.q, onChange]);

  return (
    <div className={styles.bar} role="group" aria-label="Filters">
      <label className={styles.search}>
        <Icon name="search" />
        <span className="visually-hidden">Search problems</span>
        <input type="search" placeholder="Search" value={q} onChange={(e) => setQ(e.target.value)} />
      </label>
      <div className={styles.selects}>
        <FilterSelect
          label="Endpoint"
          value={filters.endpoint}
          options={[{ value: '', label: 'All' }, ...endpoints.map((e) => ({ value: e, label: e }))]}
          onChange={(endpoint) => onChange({ endpoint })}
        />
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
          options={[
            { value: '24h', label: '24 hours' },
            { value: '7d', label: '7 days' },
            { value: '30d', label: '30 days' },
          ]}
          onChange={(period) => onChange({ period: period as ProblemFilters['period'] })}
        />
        {hasActiveFilters(filters) ? (
          <Button variant="ghost" onClick={onClear}>
            Clear filters
          </Button>
        ) : null}
      </div>
      {end ? <div className={styles.end}>{end}</div> : null}
    </div>
  );
}
