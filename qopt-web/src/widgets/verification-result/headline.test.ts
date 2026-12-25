import { describe, expect, it } from 'vitest';
import { formatRange, headline } from './headline';

describe('headline of a verification result (SCR-09, ADR 0069)', () => {
  it('turns the ratio and its range into a speedup', () => {
    expect(headline({ verdict: 'IMPROVES', ratio: 0.123, ciLower: 0.12, ciUpper: 0.13 })).toEqual({
      title: '8.1x faster',
      note: '95% range 7.7x to 8.3x',
    });
  });

  it('states a slowdown and its range in the same unit', () => {
    expect(headline({ verdict: 'DEGRADES', ratio: 1.3, ciLower: 1.2, ciUpper: 1.4 })).toEqual({
      title: '1.3x slower',
      note: '95% range 1.2x to 1.4x',
    });
  });

  it('shows the range instead of one number when the result is not certain', () => {
    expect(headline({ verdict: 'INCONCLUSIVE', ratio: 0.94, ciLower: 0.81, ciUpper: 1.09 })).toEqual({
      title: '0.92x to 1.23x',
      note: 'Could be slower or faster',
    });
    expect(headline({ verdict: 'INCONCLUSIVE', ratio: 0.7, ciLower: 0.5, ciUpper: 0.97 }).note).toBe(
      '95% range of the speedup',
    );
  });

  it('claims no speedup for a neutral verdict', () => {
    expect(headline({ verdict: 'NEUTRAL', ratio: 1, ciLower: 0.98, ciUpper: 1.02 })).toEqual({
      title: 'About the same',
      note: '95% range 0.98x to 1.02x',
    });
  });

  it('uses two decimals only when one hides the range', () => {
    expect(formatRange(4.35, 4.76)).toBe('4.3x to 4.8x');
    expect(formatRange(1.01, 1.04)).toBe('1.01x to 1.04x');
  });
});
