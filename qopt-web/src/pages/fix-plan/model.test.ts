import { describe, expect, it } from 'vitest';
import type { EndpointLoad, FixStep, PlannedFix, SuggestionKind } from '@/shared/api';
import { effect, endpointQueries, planSteps } from './model';

const load = (queries: number, repeated: number, ms: number | null = 1): EndpointLoad => ({
  requests: 10,
  queriesPerRequest: queries,
  problemQueriesPerRequest: repeated,
  problemQueryMs: ms,
});

function fix(step: FixStep, more: Partial<PlannedFix> = {}, kind: SuggestionKind = 'N_PLUS_ONE_FIX') {
  return {
    id: 1,
    problemId: 1,
    problemTitle: 'p',
    title: 't',
    suggestion: {
      id: 1,
      problemId: 1,
      problemTitle: 'p',
      kind,
      status: 'UNVERIFIED',
      title: 't',
      problemIds: [1],
    },
    step,
    change: 'c',
    endpoint: 'GET /owners',
    addedAt: '2026-12-26T00:00:00Z',
    live: 'WAITING',
    ...more,
  } satisfies PlannedFix;
}

describe('planSteps (SCR-19)', () => {
  it.each<[FixStep[], number]>([
    [['TEST', 'DONE'], 1],
    [['TESTING', 'ACCEPT'], 1],
    [['ACCEPT', 'NO_EFFECT'], 2],
    [['CHANGE_CODE', 'REJECTED'], 3],
    [['CANNOT_TEST'], 3],
    [['CHECK_LIVE', 'DONE'], 4],
    [['DONE', 'NO_EFFECT'], 5],
  ])('%s -> step %i', (steps, current) => {
    expect(planSteps(steps.map((s) => fix(s))).current).toBe(current);
  });
});

describe('effect', () => {
  it('compares executions per request, and for an index the time of the query', () => {
    const loads = { before: load(44, 22, 9.61), after: load(23, 1, 1.24) };
    expect(effect(fix('DONE', loads))).toEqual({ before: '22', after: '1', unit: 'per request' });
    expect(effect(fix('DONE', loads, 'CREATE_INDEX'))).toEqual({ before: '9.6', after: '1.2', unit: 'ms' });
  });

  it('compares the time with a connection, the longest one where only some requests keep it', () => {
    const held = (median: number, max: number) => ({ ...load(3, 1), heldMedianMs: median, heldMaxMs: max });
    expect(effect(fix('DONE', { before: held(4000, 9000), after: held(0, 200) }))).toEqual({
      before: '4.0 s',
      after: 'under 0.1 s',
      unit: 'with a connection',
    });
    expect(effect(fix('CHECK_LIVE', { before: held(0, 6000) }))).toEqual({
      before: '6.0 s',
      after: null,
      unit: 'with a connection at most',
    });
  });

  it('says nothing without recorded requests', () => {
    expect(effect(fix('TEST'))).toBeNull();
    expect(effect(fix('TEST', { before: load(1, 1, null) }, 'CREATE_INDEX'))).toBeNull();
  });
});

describe('endpointQueries', () => {
  it('has one row per endpoint with the load of the last change', () => {
    const fixes = [
      fix('DONE', { before: load(44, 22), after: load(23, 1), codeChangedAt: '2026-12-26T01:00:00Z' }),
      fix('DONE', { before: load(44, 14), after: load(10, 1), codeChangedAt: '2026-12-26T02:00:00Z' }),
      fix('TEST', { endpoint: 'GET /vets', before: load(7, 5) }),
      fix('TEST', { endpoint: null, before: load(7, 5) }),
    ];
    expect(endpointQueries(fixes)).toEqual([
      { endpoint: 'GET /owners', before: 44, after: 10 },
      { endpoint: 'GET /vets', before: 7, after: null },
    ]);
  });
});
