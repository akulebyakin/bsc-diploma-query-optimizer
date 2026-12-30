import { describe, expect, it } from 'vitest';
import type { EndpointLoad, FixStep, PlannedFix, ProblemSummary, SuggestionKind } from '@/shared/api';
import { effect, fixedBy, fixedRows, lostFix, placeOf, shortTitle } from '@/entities/fix-plan';
import { canGoIntoCode, endpointQueries, instructionsFor, planSteps, tickedAtFirst } from './model';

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
    liveMeasure: 'QUERIES',
    ...more,
  } satisfies PlannedFix;
}

describe('planSteps (SCR-19)', () => {
  it('has one list of what is not in the code, whatever its test says, and the live check (ADR 0110)', () => {
    const open: FixStep[] = ['TEST', 'TESTING', 'NO_EFFECT', 'REJECTED', 'CHANGE_CODE', 'CANNOT_TEST'];
    const { change, check } = planSteps([...open, 'CHECK_LIVE' as const, 'DONE' as const].map((s) => fix(s)));
    expect(change.map((f) => f.step)).toEqual(open);
    expect(check.map((f) => f.step)).toEqual(['CHECK_LIVE']);
  });

  it('puts the fixes of one request together', () => {
    const of = (id: number, endpoint: string) => fix('TEST', { id, endpoint });
    const { change } = planSteps([of(1, 'GET /a'), of(2, 'GET /b'), of(3, 'GET /a')]);
    expect(change.map((f) => f.id)).toEqual([1, 3, 2]);
  });

  it('ticks an untested fix, but not one that is tested now or showed no gain', () => {
    const ticked = (['TEST', 'CANNOT_TEST', 'CHANGE_CODE', 'TESTING', 'NO_EFFECT'] as const).filter((s) =>
      tickedAtFirst(fix(s)),
    );
    expect(ticked).toEqual(['TEST', 'CANNOT_TEST', 'CHANGE_CODE']);
    expect(canGoIntoCode(fix('NO_EFFECT'))).toBe(true);
    expect(canGoIntoCode(fix('REJECTED'))).toBe(false);
  });
});

describe('fixedRows (SCR-22, ADR 0110)', () => {
  const problem = (id: number, status: 'OPEN' | 'NOT_DETECTED') =>
    ({ id, status, lastDetectedAt: '2026-12-26T10:00:00Z' }) as ProblemSummary;

  it('has a row for every fix that works live, also two of one problem, and for problems that went away', () => {
    const done = (id: number, problemId: number, at: string) =>
      fix('DONE', { id, problemId, fixedAt: at, suggestion: null });
    const rows = fixedRows(
      [
        done(1, 1, '2026-12-26T01:00:00Z'),
        done(2, 1, '2026-12-26T02:00:00Z'),
        done(3, 9, '2026-12-26T03:00:00Z'),
      ],
      [problem(1, 'OPEN'), problem(2, 'NOT_DETECTED'), problem(3, 'OPEN')],
    );
    expect(rows.map((r) => [r.fix?.id, r.problem?.id])).toEqual([
      [3, undefined],
      [2, 1],
      [1, 1],
      [undefined, 2],
    ]);
  });
});

describe('shortTitle', () => {
  it('leaves the settings to the change', () => {
    expect(
      shortTitle(
        'Send the 12 INSERTs of one request as one JDBC batch: hibernate.jdbc.batch_size=12 for all',
      ),
    ).toBe('Send the 12 INSERTs of one request as one JDBC batch');
    expect(shortTitle('Same query repeated: pets')).toBe('Same query repeated: pets');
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

  it('opens it again at once when the application runs without the fix (ADR 0114)', () => {
    const lost = { ...done, lostAt: '2026-12-26T09:30:00Z' };
    expect(lostFix([lost], 1)).toBe(lost);
    expect(fixedBy([lost], problem)).toBeUndefined();
    expect(placeOf([lost], problem)).toBe('OPEN');
    expect(placeOf([lost], { ...problem, status: 'WONT_FIX' })).toBe('WONT_FIX');
    // a newer fix that works counts
    const newer = fix('DONE', { id: 2, fixedAt: '2026-12-26T09:40:00Z' });
    expect(lostFix([lost, newer], 1)).toBeUndefined();
    expect(placeOf([lost, newer], problem)).toBe('NOT_DETECTED');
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
  it('compares executions per request, and for a slow query its time', () => {
    const loads = { before: load(44, 22, 9.61), after: load(23, 1, 1.24) };
    expect(effect(fix('DONE', loads))).toEqual({
      before: '22',
      after: '1',
      now: null,
      bars: { before: 100, after: (1 / 22) * 100, now: 0 },
      unit: 'queries per request',
    });
    expect(effect(fix('DONE', { ...loads, liveMeasure: 'TIME' }))).toMatchObject({
      before: '9.6',
      after: '1.2',
      unit: 'ms per query',
    });
  });

  it('says in words that the query is gone (ADR 0111)', () => {
    expect(effect(fix('DONE', { before: load(4, 1), after: load(3, 0) }))).toMatchObject({
      gone: true,
      unit: 'Old query no longer runs',
    });
  });

  it('compares the time with a connection, the longest one where only some requests keep it', () => {
    const held = (median: number, max: number) => ({ ...load(3, 1), heldMedianMs: median, heldMaxMs: max });
    expect(effect(fix('DONE', { before: held(4000, 9000), after: held(0, 200) }))).toMatchObject({
      before: '4.0 s',
      after: 'under 0.1 s',
      unit: 'with a connection',
    });
    expect(effect(fix('CHECK_LIVE', { before: held(0, 6000) }))).toMatchObject({
      before: '6.0 s',
      after: null,
      unit: 'with a connection at most',
    });
  });

  it('shows what runs now when the fix was lost, the longest bar full (ADR 0114)', () => {
    const lost = {
      before: load(24, 10),
      after: load(2, 1),
      now: load(24, 20),
      lostAt: '2026-12-26T09:30:00Z',
    };
    expect(effect(fix('DONE', lost))).toMatchObject({
      before: '10',
      after: '1',
      now: '20',
      bars: { before: 50, after: 5, now: 100 },
    });
    expect(effect(fix('DONE', { ...lost, after: load(2, 0) }))).toMatchObject({ after: '0', now: '20' });
  });

  it('has no numbers after for a fix that no request can show', () => {
    const none = { ...load(0, 0), requests: 0 };
    expect(effect(fix('DONE', { before: load(4, 1), after: none }))?.after).toBeNull();
  });

  it('says nothing without recorded requests', () => {
    expect(effect(fix('TEST'))).toBeNull();
    expect(effect(fix('TEST', { before: load(1, 1, null), liveMeasure: 'TIME' }))).toBeNull();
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
