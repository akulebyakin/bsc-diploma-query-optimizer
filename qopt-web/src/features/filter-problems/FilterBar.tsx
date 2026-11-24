import { useEffect, useState } from 'react';
import { hasActiveFilters, type ProblemFilters } from '@/entities/problem';
import { Button, FilterSelect, Icon } from '@/shared/ui';
import styles from './FilterBar.module.css';

interface Props {
  filters: ProblemFilters;
  endpoints: string[];
  onChange: (patch: Partial<ProblemFilters>) => void;
  onClear: () => void;
}

/** SCR-05 filter bar: Endpoint, Type, Status, Period, search, and "Clear filters" when any is set. */
export function FilterBar({ filters, endpoints, onChange, onClear }: Props) {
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
        <input
          type="search"
          placeholder="Search problems or code"
          value={q}
          onChange={(e) => setQ(e.target.value)}
        />
      </label>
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
          { value: 'N_PLUS_ONE', label: 'Repeated queries (N+1)' },
          { value: 'FULL_SCAN', label: 'Full table scan' },
        ]}
        onChange={(type) => onChange({ type: type as ProblemFilters['type'] })}
      />
      <FilterSelect
        label="Status"
        value={filters.status}
        options={[
          { value: 'OPEN', label: 'Open' },
          { value: 'NOT_DETECTED', label: 'Not found in the latest analysis' },
          { value: 'ALL', label: 'All' },
        ]}
        onChange={(status) => onChange({ status: status as ProblemFilters['status'] })}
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
  );
}
