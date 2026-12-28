import type { FixStep, PlannedFix } from '@/shared/api';

/** The steps of the plan and which fixes wait in each (ADR 0107). */
export interface PlanSteps {
  /** Waits for a test, is tested, or the test showed no gain. */
  test: PlannedFix[];
  change: PlannedFix[];
  check: PlannedFix[];
}

const of = (fixes: readonly PlannedFix[], ...steps: FixStep[]) => fixes.filter((f) => steps.includes(f.step));

export function planSteps(fixes: readonly PlannedFix[]): PlanSteps {
  return {
    test: of(fixes, 'TEST', 'TESTING', 'NO_EFFECT', 'REJECTED'),
    // A fix of a query that changes data cannot be tested, so the code is the next step.
    change: of(fixes, 'CHANGE_CODE', 'CANNOT_TEST'),
    check: of(fixes, 'CHECK_LIVE'),
  };
}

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
