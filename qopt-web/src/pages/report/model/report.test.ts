import { describe, expect, it } from 'vitest';
import type { ProblemSummary, SuggestionSummary, VerificationSummary } from '@/shared/api';
import { buildReport, reportCsv } from './report';

const now = new Date('2026-12-03T12:00:00Z');
const hoursAgo = (h: number) => new Date(now.getTime() - h * 3600_000).toISOString();

const problem = (id: number, patch: Partial<ProblemSummary> = {}): ProblemSummary => ({
  id,
  type: 'FULL_SCAN',
  status: 'OPEN',
  title: `Problem ${id}`,
  summary: '',
  endpoint: 'GET /owners',
  placeInCode: null,
  calls: 10,
  shareOfTime: 0.1,
  totalDurationMs: 100,
  lastDetectedAt: hoursAgo(1),
  activity: [],
  leadProblemId: id,
  ...patch,
});

const suggestion = (id: number, patch: Partial<SuggestionSummary> = {}): SuggestionSummary => ({
  id,
  problemId: 1,
  problemTitle: 'Problem 1',
  kind: 'CREATE_INDEX',
  status: 'UNVERIFIED',
  title: `Suggestion ${id}`,
  verdict: null,
  speedup: null,
  lastVerificationId: null,
  lastTestedAt: null,
  problemIds: [],
  ...patch,
});

const verification = (id: number, requestedAt: string, patch: Partial<VerificationSummary> = {}) =>
  ({
    id,
    suggestionId: 10,
    suggestionTitle: 'Suggestion 10',
    status: 'DONE',
    verdict: 'IMPROVES',
    requestedBy: 'D. K.',
    requestedAt,
    durationSeconds: 60,
    ...patch,
  }) as VerificationSummary;

describe('buildReport (ADR 0045)', () => {
  it('keeps suggestions of the reported problems or tested in the period, and verifications of the period', () => {
    const r = buildReport(
      '24h',
      now,
      [problem(1), problem(2, { type: 'N_PLUS_ONE' })],
      [
        suggestion(10, { problemId: 1 }),
        suggestion(11, { problemId: 9, problemIds: [2] }),
        suggestion(12, { problemId: 9, lastTestedAt: hoursAgo(3), status: 'VERIFIED' }),
        suggestion(13, { problemId: 9, lastTestedAt: hoursAgo(48) }),
      ],
      [
        verification(1, hoursAgo(30)),
        verification(2, hoursAgo(2)),
        verification(3, hoursAgo(1), { verdict: null, status: 'FAILED' }),
      ],
    );
    expect(r.suggestions.map((s) => s.id)).toEqual([10, 11, 12]);
    expect(r.verifications.map((v) => v.id)).toEqual([3, 2]);
    expect(r.counts).toEqual({
      problemsByType: { FULL_SCAN: 1, N_PLUS_ONE: 1 },
      suggestionsByStatus: { UNVERIFIED: 2, VERIFIED: 1 },
      verificationsByOutcome: { IMPROVES: 1, FAILED: 1 },
    });
    expect(r.from.toISOString()).toBe(hoursAgo(24));
  });

  it('uses the length of the chosen period', () => {
    const r = buildReport(
      '30d',
      now,
      [],
      [],
      [verification(1, hoursAgo(24 * 29)), verification(2, hoursAgo(24 * 31))],
    );
    expect(r.verifications.map((v) => v.id)).toEqual([1]);
  });
});

describe('reportCsv', () => {
  it('writes one row per item with its section, quoting separators and neutralising formulas', () => {
    const r = buildReport(
      '7d',
      now,
      [problem(1, { title: 'Owners, by "name"' })],
      [suggestion(10, { title: '=HYPERLINK("x")', verdict: 'IMPROVES', speedup: 8.1 })],
      [verification(5, hoursAgo(1))],
    );
    const lines = reportCsv(r).trimEnd().split('\r\n');
    expect(lines[0]).toBe('section,id,title,type,status,verdict,speedup,date,related');
    expect(lines[1]).toBe(`problem,1,"Owners, by ""name""",FULL_SCAN,OPEN,,,${hoursAgo(1)},GET /owners`);
    expect(lines[2]).toBe(
      `suggestion,10,"'=HYPERLINK(""x"")",CREATE_INDEX,UNVERIFIED,IMPROVES,8.1,,problem 1`,
    );
    expect(lines[3]).toBe(`verification,5,Suggestion 10,,DONE,IMPROVES,,${hoursAgo(1)},suggestion 10`);
    expect(lines).toHaveLength(4);
  });
});
