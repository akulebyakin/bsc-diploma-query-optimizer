import type { VerificationResult } from '@/shared/api';

/** The most runs per variant the platform accepts (V-08). */
const MAX_RUNS = 50;

/**
 * What to do after an inconclusive result (ADR 0074). The verdict needs the whole 95% range on one side of a bound of the
 * neutral range; the range narrows with the square root of the runs, so the distance of the measured ratio to the nearest
 * bound tells how many runs that takes. Null = more than the platform accepts: more runs would not help.
 */
export function runsForVerdict(
  r: Pick<VerificationResult, 'ratio' | 'ciLower' | 'ciUpper' | 'neutralLower' | 'neutralUpper'>,
  runs: number,
): number | null {
  const halfWidth = (Math.log(r.ciUpper) - Math.log(r.ciLower)) / 2;
  const distance = Math.min(
    Math.abs(Math.log(r.ratio) - Math.log(r.neutralLower)),
    Math.abs(Math.log(r.ratio) - Math.log(r.neutralUpper)),
  );
  const needed = Math.ceil((runs * (halfWidth / distance) ** 2) / 10) * 10;
  const next = Math.max(needed, Math.ceil((runs + 1) / 10) * 10);
  return Number.isFinite(next) && next <= MAX_RUNS ? next : null;
}
