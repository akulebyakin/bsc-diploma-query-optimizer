import { describe, expect, it } from 'vitest';
import { runsForVerdict } from './next-step';

const neutral = { neutralLower: 0.95, neutralUpper: 1.05 };

describe('runs that an inconclusive result needs (ADR 0074)', () => {
  it('suggests more runs when they narrow the range enough', () => {
    expect(runsForVerdict({ ...neutral, ratio: 0.85, ciLower: 0.75, ciUpper: 0.963 }, 10)).toBe(20);
  });

  it('never suggests the number of runs just used', () => {
    expect(runsForVerdict({ ...neutral, ratio: 1, ciLower: 0.97, ciUpper: 1.0501 }, 10)).toBe(20);
  });

  it('suggests none when the effect sits on the 5% bound or the runs vary too much', () => {
    expect(runsForVerdict({ ...neutral, ratio: 0.951, ciLower: 0.9, ciUpper: 1.0 }, 10)).toBeNull();
    expect(runsForVerdict({ ...neutral, ratio: 0.95, ciLower: 0.9, ciUpper: 1.0 }, 10)).toBeNull();
    expect(runsForVerdict({ ...neutral, ratio: 0.995, ciLower: 0.947, ciUpper: 1.055 }, 50)).toBeNull();
  });
});
