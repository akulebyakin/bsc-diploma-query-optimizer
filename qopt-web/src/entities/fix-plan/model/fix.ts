import type { PlannedFix, ProblemSummary, Suggestion } from '@/shared/api';
import { formatHeld } from '@/shared/lib/format';

/** An analysis still reads the requests of the day before the fix, so only a later finding means that it is back. */
const OLD_REQUESTS_MS = 24 * 60 * 60_000;

/** The fix is for this problem, or its suggestion solves it too (ADR 0034). */
const covers = (fix: PlannedFix, problemId: number) =>
  fix.problemId === problemId || Boolean(fix.suggestion?.problemIds.includes(problemId));

/** The fix that waits in the plan for the problem (ADR 0107). */
export const plannedFor = (fixes: readonly PlannedFix[] | undefined, problemId: number) =>
  fixes?.find((f) => f.step !== 'DONE' && covers(f, problemId));

/** The fix that solved the problem, the newest one; none when the problem came back after it. */
export function fixedBy(
  fixes: readonly PlannedFix[] | undefined,
  problem: Pick<ProblemSummary, 'id' | 'status' | 'lastDetectedAt'>,
): PlannedFix | undefined {
  const at = (f: PlannedFix) => Date.parse(f.fixedAt ?? f.codeChangedAt ?? f.addedAt);
  const fix = (fixes ?? [])
    .filter((f) => f.step === 'DONE' && covers(f, problem.id))
    .sort((a, b) => at(b) - at(a))[0];
  if (!fix) return undefined;
  const back = problem.status === 'OPEN' && Date.parse(problem.lastDetectedAt) > at(fix) + OLD_REQUESTS_MS;
  return back ? undefined : fix;
}

/** Where a problem stands for its reader; the platform knows only whether an analysis still finds it. */
export type ProblemPlace = 'OPEN' | 'IN_PLAN' | 'NOT_DETECTED' | 'WONT_FIX';

export function placeOf(
  fixes: readonly PlannedFix[] | undefined,
  problem: Pick<ProblemSummary, 'id' | 'status' | 'lastDetectedAt'>,
): ProblemPlace {
  if (problem.status === 'WONT_FIX') return 'WONT_FIX';
  if (plannedFor(fixes, problem.id)) return 'IN_PLAN';
  return fixedBy(fixes, problem) ? 'NOT_DETECTED' : problem.status;
}

/** 1 Choose a fix, 2 Test, 3 Change the code, 4 Check live, 5 fixed. */
export function pathStep(fix: PlannedFix | undefined): 1 | 2 | 3 | 4 | 5 {
  switch (fix?.step) {
    case undefined:
      return 1;
    case 'CHANGE_CODE':
    case 'CANNOT_TEST':
      return 3;
    case 'CHECK_LIVE':
      return 4;
    case 'DONE':
      return 5;
    default:
      return 2;
  }
}

/** A test can start: the statement only reads, and there is no result yet. */
export const testable = (
  s: Pick<Suggestion, 'changesData' | 'verdict' | 'runningVerificationId' | 'status'>,
) => !s.changesData && !s.verdict && !s.runningVerificationId && s.status !== 'REJECTED';

export const count = (n: number, one: string, many: string) => `${n} ${n === 1 ? one : many}`;
export const fixCount = (n: number) => count(n, 'fix', 'fixes');

/** "22 → 1" queries per request, the time of the query for an index, or the time with a connection; null without recorded requests. */
export function effect(fix: PlannedFix): { before: string; after: string | null; unit: string } | null {
  const { before } = fix;
  // 0 requests: the fix cannot be seen in them, for example a duplicate index
  const after = fix.after?.requests ? fix.after : null;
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

/** Whole numbers from 10, one decimal below. */
export const round = (n: number): string => (n >= 10 ? n.toFixed(0) : String(Number(n.toFixed(1))));
