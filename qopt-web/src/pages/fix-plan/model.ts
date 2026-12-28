import type { FixStep, PlannedFix } from '@/shared/api';
import { formatHeld } from '@/shared/lib/format';

/** The four steps of the plan and which fixes wait in each. */
export interface PlanSteps {
  test: PlannedFix[];
  testing: PlannedFix[];
  accept: PlannedFix[];
  change: PlannedFix[];
  check: PlannedFix[];
  done: PlannedFix[];
  /** 1 Test, 2 Accept, 3 Change code, 4 Check live; 5 when nothing is left to do. */
  current: 1 | 2 | 3 | 4 | 5;
}

const of = (fixes: readonly PlannedFix[], ...steps: FixStep[]) => fixes.filter((f) => steps.includes(f.step));

export function planSteps(fixes: readonly PlannedFix[]): PlanSteps {
  const test = of(fixes, 'TEST');
  const testing = of(fixes, 'TESTING');
  const accept = of(fixes, 'ACCEPT');
  // A fix of a query that changes data cannot be tested, so the code is the next step.
  const change = of(fixes, 'CHANGE_CODE', 'CANNOT_TEST');
  const check = of(fixes, 'CHECK_LIVE');
  const current =
    test.length + testing.length ? 1 : accept.length ? 2 : change.length ? 3 : check.length ? 4 : 5;
  return { test, testing, accept, change, check, done: of(fixes, 'DONE'), current };
}

export const count = (n: number, one: string, many: string) => `${n} ${n === 1 ? one : many}`;
export const fixCount = (n: number) => count(n, 'fix', 'fixes');

/** "22 → 1" queries per request, the time of the query for an index, or the time with a connection; null without recorded requests. */
export function effect(fix: PlannedFix): { before: string; after: string | null; unit: string } | null {
  const { before, after } = fix;
  if (!before) return null;
  if (before.heldMedianMs != null && before.heldMaxMs != null) {
    // where only some requests keep the connection, the usual time says nothing
    const usual = before.heldMedianMs >= 100;
    const held = usual ? after?.heldMedianMs : after?.heldMaxMs;
    return {
      before: formatHeld(usual ? before.heldMedianMs : before.heldMaxMs),
      after: held == null ? null : formatHeld(held),
      unit: usual ? 'with a connection' : 'with a connection at most',
    };
  }
  if (fix.suggestion?.kind === 'CREATE_INDEX') {
    if (before.problemQueryMs == null) return null;
    return {
      before: round(before.problemQueryMs),
      after: after?.problemQueryMs == null ? null : round(after.problemQueryMs),
      unit: 'ms',
    };
  }
  return {
    before: round(before.problemQueriesPerRequest),
    after: after ? round(after.problemQueriesPerRequest) : null,
    unit: 'per request',
  };
}

export interface EndpointQueries {
  endpoint: string;
  before: number;
  after: number | null;
}

/**
 * Queries of one request for each endpoint of the plan: before from its first fix, after from the fix whose code was
 * changed last, because that load holds every earlier change too.
 */
export function endpointQueries(fixes: readonly PlannedFix[]): EndpointQueries[] {
  const rows = new Map<string, EndpointQueries & { changedAt: string }>();
  for (const f of fixes) {
    if (!f.endpoint || !f.before) continue;
    const row = rows.get(f.endpoint) ?? {
      endpoint: f.endpoint,
      before: f.before.queriesPerRequest,
      after: null,
      changedAt: '',
    };
    if (f.after && (f.codeChangedAt ?? '') >= row.changedAt) {
      row.after = f.after.queriesPerRequest;
      row.changedAt = f.codeChangedAt ?? '';
    }
    rows.set(f.endpoint, row);
  }
  return [...rows.values()].map(({ endpoint, before, after }) => ({ endpoint, before, after }));
}

/** Whole numbers from 10, one decimal below. */
export const round = (n: number): string => (n >= 10 ? n.toFixed(0) : String(Number(n.toFixed(1))));
