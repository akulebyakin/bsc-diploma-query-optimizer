import { describe, expect, it } from 'vitest';
import type { ProblemSummary } from '@/shared/api/types';
import {
  applyProblemFilters,
  defaultProblemFilters,
  filtersFromParams,
  filtersToParams,
  hasActiveFilters,
} from './filter';

const row = (p: Partial<ProblemSummary> & { id: number }): ProblemSummary => ({
  type: 'N_PLUS_ONE',
  status: 'OPEN',
  title: `Problem ${p.id}`,
  summary: '',
  endpoint: 'GET /owners',
  placeInCode: null,
  calls: 1,
  shareOfTime: 0.1,
  totalDurationMs: 10,
  lastDetectedAt: '2026-11-24T08:00:00Z',
  activity: [],
  leadProblemId: p.id,
  ...p,
});

const rows = [
  row({
    id: 1,
    title: 'Same query repeated: visits',
    placeInCode: 'OwnerController.processFindForm()',
    calls: 1840,
    shareOfTime: 0.62,
  }),
  row({
    id: 2,
    type: 'FULL_SCAN',
    title: 'Search without an index: owners',
    placeInCode: 'OwnerRepository.findByLastNameStartingWith()',
    calls: 1840,
    shareOfTime: 0.31,
  }),
  row({
    id: 3,
    endpoint: 'GET /vets.html',
    title: 'Same query repeated: specialties',
    calls: 420,
    shareOfTime: 0.48,
  }),
  row({
    id: 4,
    status: 'NOT_DETECTED',
    type: 'FULL_SCAN',
    title: 'Search without an index: types',
    calls: 12,
    shareOfTime: 0.04,
  }),
];

const ids = (list: ProblemSummary[]) => list.map((p) => p.id);

describe('applyProblemFilters', () => {
  it('sorts open problems by share of time, those of one endpoint together (US2.4, ADR 0111)', () => {
    expect(ids(applyProblemFilters(rows, defaultProblemFilters))).toEqual([1, 2, 3]);
  });

  it('filters by endpoint', () => {
    expect(
      ids(applyProblemFilters(rows, { ...defaultProblemFilters, endpoint: ['GET /vets.html'] })),
    ).toEqual([3]);
  });

  it('filters by several endpoints', () => {
    const endpoint = ['GET /vets.html', 'GET /owners'];
    expect(ids(applyProblemFilters(rows, { ...defaultProblemFilters, endpoint }))).toEqual([1, 2, 3]);
  });

  it('filters by type', () => {
    expect(ids(applyProblemFilters(rows, { ...defaultProblemFilters, type: 'FULL_SCAN' }))).toEqual([2]);
  });

  it('shows problems no longer detected only when asked, or all', () => {
    expect(ids(applyProblemFilters(rows, { ...defaultProblemFilters, status: 'NOT_DETECTED' }))).toEqual([4]);
    expect(ids(applyProblemFilters(rows, { ...defaultProblemFilters, status: 'ALL' }))).toEqual([1, 2, 4, 3]);
  });

  it('searches title, endpoint and place in code without regard to letter case', () => {
    expect(ids(applyProblemFilters(rows, { ...defaultProblemFilters, q: 'get /vets' }))).toEqual([3]);
    expect(ids(applyProblemFilters(rows, { ...defaultProblemFilters, q: 'ownerrepository' }))).toEqual([2]);
    expect(ids(applyProblemFilters(rows, { ...defaultProblemFilters, q: '  VISITS ' }))).toEqual([1]);
  });

  it('sorts by calls, with share of time breaking ties', () => {
    expect(
      ids(applyProblemFilters(rows, { ...defaultProblemFilters, sort: 'calls', order: 'desc' })),
    ).toEqual([1, 2, 3]);
    expect(ids(applyProblemFilters(rows, { ...defaultProblemFilters, sort: 'calls', order: 'asc' }))).toEqual(
      [3, 2, 1],
    );
  });

  it('puts a share that was not measured last in both directions (ADR 0074)', () => {
    const some = [
      row({ id: 1, shareOfTime: null }),
      row({ id: 2, shareOfTime: 0.1 }),
      row({ id: 3, shareOfTime: 0.5 }),
    ];
    expect(ids(applyProblemFilters(some, defaultProblemFilters))).toEqual([3, 2, 1]);
    expect(ids(applyProblemFilters(some, { ...defaultProblemFilters, order: 'asc' }))).toEqual([2, 3, 1]);
  });

  it('keeps the other findings of a query under its lead finding (ADR 0074)', () => {
    const some = [
      row({ id: 1, shareOfTime: 0.7, leadProblemId: 3, type: 'FULL_SCAN' }),
      row({ id: 2, shareOfTime: 0.75 }),
      row({ id: 3, shareOfTime: 0.7, type: 'IN_MEMORY_PAGINATION' }),
      row({ id: 4, shareOfTime: 0.72 }),
    ];
    expect(ids(applyProblemFilters(some, defaultProblemFilters))).toEqual([2, 4, 3, 1]);
    // the lead is filtered out: the finding stands on its own
    expect(ids(applyProblemFilters(some, { ...defaultProblemFilters, type: 'FULL_SCAN' }))).toEqual([1]);
  });

  it('does not change the input list', () => {
    const copy = [...rows];
    applyProblemFilters(rows, { ...defaultProblemFilters, order: 'asc' });
    expect(rows).toEqual(copy);
  });
});

describe('filters in the URL', () => {
  it('reads defaults from an empty address and ignores unknown values', () => {
    expect(filtersFromParams(new URLSearchParams('type=WRONG&sort=x'))).toEqual(defaultProblemFilters);
  });

  it('writes only values that differ from the defaults, so links stay short', () => {
    const params = filtersToParams({
      ...defaultProblemFilters,
      endpoint: ['GET /owners'],
      type: 'N_PLUS_ONE',
    });
    expect(params.toString()).toBe('endpoint=GET+%2Fowners&type=N_PLUS_ONE');
    expect(filtersFromParams(params)).toEqual({
      ...defaultProblemFilters,
      endpoint: ['GET /owners'],
      type: 'N_PLUS_ONE',
    });
  });

  it('knows when "Clear filters" is needed', () => {
    expect(hasActiveFilters(defaultProblemFilters)).toBe(false);
    expect(hasActiveFilters({ ...defaultProblemFilters, q: 'owners' })).toBe(true);
    expect(hasActiveFilters({ ...defaultProblemFilters, sort: 'calls' })).toBe(false);
  });
});
