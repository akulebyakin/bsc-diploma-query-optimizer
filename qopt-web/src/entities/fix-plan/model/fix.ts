import type { EndpointLoad, PlannedFix, ProblemSummary, Suggestion } from '@/shared/api';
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

/**
 * The problem is back after its fix had worked: the live check no longer sees the effect since a restart of the
 * application (ADR 0114), or an analysis found the problem again.
 */
export const isBack = (fix: PlannedFix, problem: Found | undefined) =>
  Boolean(fix.lostAt) ||
  (problem?.status === 'OPEN' && Date.parse(problem.lastDetectedAt) > doneAt(fix) + OLD_REQUESTS_MS);

const newestDone = (fixes: readonly PlannedFix[] | undefined, problemId: number) =>
  (fixes ?? [])
    .filter((f) => f.step === 'DONE' && covers(f, problemId))
    .sort((a, b) => doneAt(b) - doneAt(a))[0];

/** The fix that solved the problem, the newest one; none when the problem came back after it. */
export function fixedBy(
  fixes: readonly PlannedFix[] | undefined,
  problem: Pick<ProblemSummary, 'id'> & Found,
): PlannedFix | undefined {
  const fix = newestDone(fixes, problem.id);
  return fix && !isBack(fix, problem) ? fix : undefined;
}

/** The fix that worked until the application started without it (ADR 0114). */
export function lostFix(fixes: readonly PlannedFix[] | undefined, problemId: number): PlannedFix | undefined {
  const fix = newestDone(fixes, problemId);
  return fix?.lostAt ? fix : undefined;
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
  if (lostFix(fixes, problem.id)) return 'OPEN';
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
  /** Only when the fix was lost (ADR 0114). */
  now: string | null;
  /** The same numbers as lengths of bars, in percent of the longest one. */
  bars: { before: number; after: number; now: number };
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
  const compare = (
    of: (load: EndpointLoad) => number | null | undefined,
    format: (value: number) => string,
    unit: string,
  ): Effect | null => {
    const [b, a, n] = [before, after, fix.now].map((load) => (load ? (of(load) ?? null) : null));
    if (b == null) return null;
    const longest = Math.max(b, a ?? 0, n ?? 0) || 1;
    const bar = (value: number | null | undefined) => ((value ?? 0) / longest) * 100;
    return {
      before: format(b),
      after: a == null ? null : format(a),
      now: n == null ? null : format(n),
      bars: { before: bar(b), after: bar(a), now: bar(n) },
      unit,
    };
  };
  if (before.heldMedianMs != null && before.heldMaxMs != null)
    // where only some requests keep the connection, the usual time says nothing
    return before.heldMedianMs >= 100
      ? compare((l) => l.heldMedianMs, formatHeld, 'with a connection')
      : compare((l) => l.heldMaxMs, formatHeld, 'with a connection at most');
  const gone = after?.problemQueriesPerRequest === 0;
  const numbers =
    fix.liveMeasure === 'TIME' && !gone
      ? compare((l) => l.problemQueryMs, round, 'ms per query')
      : compare((l) => l.problemQueriesPerRequest, round, 'queries per request');
  return gone && numbers ? { ...numbers, unit: 'Old query no longer runs', gone } : numbers;
}

/** Whole numbers from 10, one decimal below. */
export const round = (n: number): string => (n >= 10 ? n.toFixed(0) : String(Number(n.toFixed(1))));
