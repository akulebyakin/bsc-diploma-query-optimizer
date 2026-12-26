import { describe, expect, it } from 'vitest';
import type { ComparedWork, TimeRatio, VersionComparison } from '@/shared/api';
import { choose, outcomeOf, summaryOf, workOf } from './comparison';

const ratio = (value: number, verdict: TimeRatio['verdict']): TimeRatio => ({
  ratio: value,
  ciLower: value * 0.9,
  ciUpper: value * 1.1,
  verdict,
});
const figures = { runs: 30, statementsPerRun: 3, databaseMs: 10, responseMs: 20 };
const work = (patch: Partial<ComparedWork>): ComparedWork => ({
  name: 'GET /a',
  before: figures,
  after: figures,
  ...patch,
});
const compared = (works: ComparedWork[]): VersionComparison => ({
  evidence: 'TWO_TEST_RUNS',
  before: { version: '1.0', runs: 1 },
  after: { version: '1.1', runs: 1 },
  minimumRuns: 20,
  works,
});

describe('outcomeOf', () => {
  const of = (w: ComparedWork) => outcomeOf(w, compared([w]));

  it('says how many times slower or faster, with the range the right way round', () => {
    expect(of(work({ verdict: 'DEGRADES', response: ratio(2, 'DEGRADES') }))).toMatchObject({
      label: 'Slower',
      detail: '2.0× · 1.80 to 2.20',
    });
    expect(of(work({ verdict: 'IMPROVES', response: ratio(0.5, 'IMPROVES') }))).toMatchObject({
      label: 'Faster',
      detail: '2.0× · 1.82 to 2.22',
    });
  });

  it('uses the database time where the whole time was not measured', () => {
    const old = { ...figures, responseMs: null };
    expect(
      of(work({ before: old, after: old, verdict: 'DEGRADES', database: ratio(3, 'DEGRADES') })),
    ).toMatchObject({ label: 'Slower', detail: '3.0× · 2.70 to 3.30 · database time' });
  });

  it('gives no verdict for too few runs or work that one version did not run', () => {
    expect(of(work({ after: { ...figures, runs: 12 } }))).toMatchObject({
      label: 'Too few runs',
      detail: '12 runs, needs 20',
    });
    const gone: ComparedWork = { name: 'GET /a', before: figures };
    expect(of(gone)).toMatchObject({ label: 'Only in 1.0', detail: null });
    const added: ComparedWork = { name: 'GET /a', after: figures };
    expect(of(added)).toMatchObject({ label: 'Only in 1.1', detail: null });
    expect(of(work({}))).toMatchObject({ label: 'Not measured' });
  });
});

describe('summaryOf', () => {
  const slower = work({ verdict: 'DEGRADES', response: ratio(2, 'DEGRADES') });
  const faster = work({ verdict: 'IMPROVES', response: ratio(0.5, 'IMPROVES') });
  const same = work({ verdict: 'NEUTRAL', response: ratio(1, 'NEUTRAL') });
  const few = work({ after: { ...figures, runs: 3 } });

  it('leads with what is slower and counts the rest', () => {
    expect(summaryOf(compared([slower, faster, same, few]))).toEqual({
      title: '1 of 4 is slower',
      rest: '1 faster, 1 without a difference, 1 with too few runs',
      slower: true,
    });
    expect(summaryOf(compared([slower, slower]))).toMatchObject({ title: '2 of 2 are slower', rest: '' });
  });

  it('never calls a comparison without a slower or faster work faster', () => {
    expect(summaryOf(compared([faster, same]))).toMatchObject({ title: '1 of 2 is faster', slower: false });
    expect(summaryOf(compared([same]))).toMatchObject({ title: 'No difference', rest: '' });
    expect(summaryOf(compared([same, few]))).toMatchObject({
      title: 'No difference in 1 of 2',
      rest: '1 with too few runs',
    });
    expect(summaryOf(compared([few]))).toMatchObject({ title: 'No verdict yet' });
  });
});

describe('choose', () => {
  const v = (version: string, source: 'TESTS' | 'APPLICATION') => ({
    version,
    source,
    runs: 1,
    firstRunAt: '2026-11-26T09:00:00Z',
    lastRunAt: '2026-11-26T09:00:00Z',
  });
  const none = { before: null, after: null, source: null };

  it('compares the two last used versions, tests first', () => {
    const versions = [v('3', 'APPLICATION'), v('2', 'TESTS'), v('2', 'APPLICATION'), v('1', 'TESTS')];
    expect(choose(versions, none)).toMatchObject({ source: 'TESTS', before: '1', after: '2' });
    expect(choose(versions, { ...none, source: 'APPLICATION' })).toMatchObject({ before: '2', after: '3' });
  });

  it('takes the source that has two versions and ignores a version that is gone', () => {
    const versions = [v('3', 'TESTS'), v('3', 'APPLICATION'), v('2', 'APPLICATION')];
    expect(choose(versions, none)).toMatchObject({ source: 'APPLICATION', before: '2', after: '3' });
    expect(choose(versions, { ...none, before: 'x' })).toMatchObject({ before: '2' });
  });

  it('has nothing to compare with one version', () => {
    expect(choose([], none)).toMatchObject({ source: 'TESTS', before: null, after: null });
    expect(choose([v('3', 'TESTS')], none)).toMatchObject({ before: null, after: '3' });
  });
});

describe('workOf', () => {
  it('names the kind of work', () => {
    expect(workOf('GET /owners')).toEqual({ name: 'GET /owners', kind: 'Request' });
    expect(workOf('JOB ReminderJob.sendDue')).toEqual({ name: 'ReminderJob.sendDue', kind: 'Scheduled job' });
    expect(workOf('KAFKA VisitListener.on')).toEqual({ name: 'VisitListener.on', kind: 'Kafka listener' });
    expect(workOf('ACTIVITY Order/Ship')).toEqual({ name: 'Order/Ship', kind: 'Activity' });
  });
});
