import type { PlannedFix } from '@/shared/api';

/** The steps of the plan and which fixes wait in each (ADR 0107, ADR 0110). */
export interface PlanSteps {
  /** The code does not have it yet; the test is a state of the fix, not a step before this one. */
  change: PlannedFix[];
  check: PlannedFix[];
}

export const planSteps = (fixes: readonly PlannedFix[]): PlanSteps => ({
  change: byRequest(fixes.filter((f) => f.step !== 'CHECK_LIVE' && f.step !== 'DONE')),
  check: fixes.filter((f) => f.step === 'CHECK_LIVE'),
});

/** Fixes of one request stand together, in the order in which the requests came into the plan. */
function byRequest(fixes: PlannedFix[]): PlannedFix[] {
  const order = [...new Set(fixes.map((f) => f.endpoint ?? ''))];
  return order.flatMap((endpoint) => fixes.filter((f) => (f.endpoint ?? '') === endpoint));
}

/** The team decides, so every fix can go into the code, except one that was rejected as a suggestion. */
export const canGoIntoCode = (fix: PlannedFix) => fix.step !== 'REJECTED';

/** Ticked until the user says otherwise: a running test may still speak against the fix, and one without a gain did. */
export const tickedAtFirst = (fix: PlannedFix) =>
  canGoIntoCode(fix) && fix.step !== 'TESTING' && fix.step !== 'NO_EFFECT';

export const untested = (fix: PlannedFix) => !fix.suggestion?.verdict && fix.step !== 'CHANGE_CODE';

/** The text for Claude Code with the chosen fixes only; the platform writes it for all that are ready. */
export function instructionsFor(text: string, ids: readonly number[]): string {
  return text
    .split('\n## ')
    .filter((part) => !/^Fix \d+:/.test(part) || ids.some((id) => part.startsWith(`Fix ${id}:`)))
    .join('\n## ')
    .replace(/fixIds \[[^\]]*\]/, `fixIds [${ids.join(', ')}]`);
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
