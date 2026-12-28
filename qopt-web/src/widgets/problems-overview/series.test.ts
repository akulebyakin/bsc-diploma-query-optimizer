import { describe, expect, it } from 'vitest';
import type { ProblemSummary } from '@/shared/api';
import { pointsOf, sumSeries, ticksOf } from './series';

const p = (activity: number[]) => ({ activity }) as ProblemSummary;

describe('problem queries chart (ADR 0062)', () => {
  it('adds the rows part by part', () => {
    expect(sumSeries([p([1, 2, 3]), p([10, 0, 5])])).toEqual([11, 2, 8]);
    expect(sumSeries([])).toEqual([]);
  });

  it('labels 24 hours with four hours and "now", longer periods with their start', () => {
    expect(ticksOf('24h', new Date(2026, 11, 21, 9, 30))).toEqual([
      '10:00',
      '16:00',
      '22:00',
      '04:00',
      'now',
    ]);
    expect(ticksOf('7d')).toEqual(['7 days ago', 'today']);
  });

  it('names the hour or the day of each point (ADR 0100)', () => {
    const now = new Date(2026, 11, 21, 9, 30);
    expect(pointsOf([1200, 7], '24h', now)).toEqual(['07:30–08:30 · 1,200', '08:30–09:30 · 7']);
    expect(pointsOf([5, 0], '7d', now)).toEqual(['20 Dec · 5', 'today · 0']);
  });
});
