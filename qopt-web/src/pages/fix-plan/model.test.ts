import { describe, expect, it } from 'vitest';
import type { EndpointLoad, FixStep, PlannedFix, SuggestionKind } from '@/shared/api';
import { effect, fixedBy, placeOf } from '@/entities/fix-plan';
import { endpointQueries, instructionsFor, planSteps } from './model';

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
    liveSeen: 0,
    liveNeeded: 1,
    ...more,
  } satisfies PlannedFix;
}

describe('planSteps (SCR-19)', () => {
  it('puts each fix under what happens to it now', () => {
    const steps: FixStep[] = [
      'TEST',
      'TESTING',
      'NO_EFFECT',
      'REJECTED',
      'CHANGE_CODE',
      'CANNOT_TEST',
      'CHECK_LIVE',
      'DONE',
    ];
    const { test, change, check } = planSteps(steps.map((s) => fix(s)));
    expect(test.map((f) => f.step)).toEqual(['TEST', 'TESTING', 'NO_EFFECT', 'REJECTED']);
    expect(change.map((f) => f.step)).toEqual(['CHANGE_CODE', 'CANNOT_TEST']);
    expect(check.map((f) => f.step)).toEqual(['CHECK_LIVE']);
  });
});

describe('placeOf and fixedBy (ADR 0107)', () => {
  const problem = { id: 1, status: 'OPEN' as const, lastDetectedAt: '2026-12-26T10:00:00Z' };
  const done = fix('DONE', { fixedAt: '2026-12-26T09:00:00Z' });

  it('shows an open problem in the plan, and as fixed once its fix works live', () => {
    expect(placeOf(undefined, problem)).toBe('OPEN');
    expect(placeOf([fix('CHECK_LIVE')], problem)).toBe('IN_PLAN');
    expect(placeOf([done], problem)).toBe('NOT_DETECTED');
    expect(placeOf([done], { ...problem, status: 'WONT_FIX' })).toBe('WONT_FIX');
  });

  it('opens it again when an analysis finds it a day after the fix', () => {
    const back = { ...problem, lastDetectedAt: '2026-12-27T09:00:01Z' };
    expect(fixedBy([done], back)).toBeUndefined();
    expect(placeOf([done], back)).toBe('OPEN');
  });

  it('counts a fix for every problem that its suggestion solves (ADR 0034)', () => {
    const shared = { ...done, problemId: 2 };
    expect(fixedBy([shared], problem)).toBe(shared);
    expect(fixedBy([{ ...shared, suggestion: null }], problem)).toBeUndefined();
  });
});

describe('instructionsFor', () => {
  it('keeps the chosen fixes, the rules and only their ids', () => {
    const text =
      'Apply.\n\n## Fix 2: A\n- x\n\n## Fix 21: B\n- y\n\n## Rules\n- call it with fixIds [2, 21].';
    expect(instructionsFor(text, [2])).toBe(
      'Apply.\n\n## Fix 2: A\n- x\n\n## Rules\n- call it with fixIds [2].',
    );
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

  it('has no numbers after for a fix that no request can show', () => {
    const none = { ...load(0, 0), requests: 0 };
    expect(effect(fix('DONE', { before: load(4, 1), after: none }))?.after).toBeNull();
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
