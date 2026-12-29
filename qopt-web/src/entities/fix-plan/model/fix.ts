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

const doneAt = (f: PlannedFix) => Date.parse(f.fixedAt ?? f.codeChangedAt ?? f.addedAt);

type Found = Pick<ProblemSummary, 'status' | 'lastDetectedAt'>;

/** An analysis found the problem again after its fix had worked. */
export const foundAgain = (fix: PlannedFix, problem: Found) =>
  problem.status === 'OPEN' && Date.parse(problem.lastDetectedAt) > doneAt(fix) + OLD_REQUESTS_MS;

/** The fix that solved the problem, the newest one; none when the problem came back after it. */
export function fixedBy(
  fixes: readonly PlannedFix[] | undefined,
  problem: Pick<ProblemSummary, 'id'> & Found,
): PlannedFix | undefined {
  const fix = (fixes ?? [])
    .filter((f) => f.step === 'DONE' && covers(f, problem.id))
    .sort((a, b) => doneAt(b) - doneAt(a))[0];
  return fix && !foundAgain(fix, problem) ? fix : undefined;
}

export interface FixedRow {
  /** None when the problem went away without a fix of the plan. */
  fix?: PlannedFix;
  problem?: ProblemSummary;
  at: string;
}

/**
 * The page "Fixed" and its count in the menu (ADR 0110): every fix that works live, then the problems that an analysis
 * no longer finds although the plan had no fix for them.
 */
export function fixedRows(
  fixes: readonly PlannedFix[] | undefined,
  problems: readonly ProblemSummary[],
): FixedRow[] {
  const done = (fixes ?? []).filter((f) => f.step === 'DONE');
  const newest = (a: FixedRow, b: FixedRow) => b.at.localeCompare(a.at);
  return [
    ...done
      .map((fix) => ({
        fix,
        problem: problems.find((p) => p.id === fix.problemId),
        at: fix.fixedAt ?? fix.codeChangedAt ?? fix.addedAt,
      }))
      .sort(newest),
    ...problems
      .filter((p) => p.status === 'NOT_DETECTED' && !(fixes ?? []).some((f) => covers(f, p.id)))
      .map((problem) => ({ problem, at: problem.lastDetectedAt }))
      .sort(newest),
  ];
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

/** Why a test on a database copy cannot show the effect of a fix; its query changes data, or the change is only in the code (ADR 0111). */
export const noTestReason = (changesData: boolean) =>
  changesData
    ? 'A test only runs queries that read. This one changes data. After the change, "Check live" in Fix plan compares new requests with the old ones.'
    : 'This fix changes the code of your application, not one SQL query, so a test has nothing to run. After the change, "Check live" in Fix plan compares new requests with the old ones.';

/** The name of a fix without the settings that some titles add after a colon; the change itself holds them. */
export const shortTitle = (title: string) => /^([^:]{10,}): .*[=(]/.exec(title)?.[1] ?? title;

export const count = (n: number, one: string, many: string) => `${n} ${n === 1 ? one : many}`;
export const fixCount = (n: number) => count(n, 'fix', 'fixes');

export interface Effect {
  before: string;
  after: string | null;
  unit: string;
  /** New requests no longer send the query: there is no number to compare, and "1 → 0" says nothing (ADR 0111). */
  gone?: boolean;
}

/** "22 → 1" queries per request, the time of the query, or the time with a connection; null without recorded requests. */
export function effect(fix: PlannedFix): Effect | null {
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
  if (after?.problemQueriesPerRequest === 0)
    return { before: '', after: '', unit: 'Old query no longer runs', gone: true };
  if (fix.liveMeasure === 'TIME') {
    if (before.problemQueryMs == null) return null;
    return {
      before: round(before.problemQueryMs),
      after: after?.problemQueryMs == null ? null : round(after.problemQueryMs),
      unit: 'ms per query',
    };
  }
  return {
    before: round(before.problemQueriesPerRequest),
    after: after ? round(after.problemQueriesPerRequest) : null,
    unit: 'queries per request',
  };
}

/** Whole numbers from 10, one decimal below. */
export const round = (n: number): string => (n >= 10 ? n.toFixed(0) : String(Number(n.toFixed(1))));
