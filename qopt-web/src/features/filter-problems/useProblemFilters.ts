import { useCallback, useMemo } from 'react';
import { useSearchParams } from 'react-router';
import {
  defaultProblemFilters,
  filtersFromParams,
  filtersToParams,
  type ProblemFilters,
} from '@/entities/problem';

/** Problem filters as URL state: sharable links, Back works, a reload keeps them (3.2). */
export function useProblemFilters() {
  const [params, setParams] = useSearchParams();
  const filters = useMemo(() => filtersFromParams(params), [params]);
  const update = useCallback(
    (patch: Partial<ProblemFilters>) =>
      setParams(filtersToParams({ ...filtersFromParams(params), ...patch }), { replace: true }),
    [params, setParams],
  );
  const clear = useCallback(
    () =>
      setParams(filtersToParams({ ...defaultProblemFilters, sort: filters.sort, order: filters.order }), {
        replace: true,
      }),
    [filters.sort, filters.order, setParams],
  );
  return { filters, update, clear, search: params.toString() };
}
