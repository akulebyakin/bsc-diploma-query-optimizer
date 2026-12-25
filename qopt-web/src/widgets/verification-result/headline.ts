import type { VerificationResult } from '@/shared/api';
import { formatSpeedup } from '@/shared/lib/format';

/**
 * "7.7x to 8.3x"; two decimals near 1x, where one would hide the slower side ("0.96x to 1.06x"), and when one would show
 * the same number twice.
 */
export function formatRange(low: number, high: number): string {
  const nearOne = low < 1.1 && high < 10;
  const digits = nearOne || low.toFixed(1) === high.toFixed(1) ? 2 : 1;
  return `${low.toFixed(digits)}x to ${high.toFixed(digits)}x`;
}

/**
 * The large line of the result and the line under it. The API gives the ratio after / before; readers get its inverse,
 * the speedup, everywhere (E2E-7), and for a slower result the slowdown, so that both lines use one unit.
 */
export function headline(r: Pick<VerificationResult, 'verdict' | 'ratio' | 'ciLower' | 'ciUpper'>): {
  title: string;
  note: string;
} {
  const speedupRange = formatRange(1 / r.ciUpper, 1 / r.ciLower);
  switch (r.verdict) {
    case 'INCONCLUSIVE':
      return {
        title: speedupRange,
        note: r.ciLower < 1 && r.ciUpper > 1 ? 'Could be slower or faster' : '95% range of the speedup',
      };
    case 'NEUTRAL':
      return { title: 'About the same', note: `95% range ${speedupRange}` };
    case 'DEGRADES':
      return { title: formatSpeedup(1 / r.ratio), note: `95% range ${formatRange(r.ciLower, r.ciUpper)}` };
    default:
      return { title: formatSpeedup(1 / r.ratio), note: `95% range ${speedupRange}` };
  }
}
