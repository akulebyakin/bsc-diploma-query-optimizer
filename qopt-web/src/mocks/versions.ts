import type { ApplicationVersion, ComparedWork, TimeRatio, VersionComparison } from '@/shared/api/types';
import type { MockProject } from './data';

type Source = ApplicationVersion['source'];

/** Spring PetClinic, two versions with one run of the tests each. */
const petclinic: ApplicationVersion[] = [
  {
    version: '1.5.0',
    source: 'TESTS',
    runs: 102,
    firstRunAt: '2026-11-26T10:00:01Z',
    lastRunAt: '2026-11-26T10:00:30Z',
  },
  {
    version: '1.4.0',
    source: 'TESTS',
    runs: 102,
    firstRunAt: '2026-11-26T09:00:01Z',
    lastRunAt: '2026-11-26T09:00:30Z',
  },
];

const ratio = (value: number, verdict: TimeRatio['verdict']): TimeRatio => ({
  ratio: value,
  ciLower: value * 0.99,
  ciUpper: value * 1.01,
  verdict,
});

const works: ComparedWork[] = [
  {
    name: 'GET /owners/{ownerId}',
    before: { runs: 30, statementsPerRun: 5, databaseMs: 20, responseMs: 40 },
    after: { runs: 30, statementsPerRun: 14, databaseMs: 48, responseMs: 72 },
    statements: 'MORE',
    database: ratio(2.4, 'DEGRADES'),
    response: ratio(1.8, 'DEGRADES'),
    verdict: 'DEGRADES',
  },
  {
    name: 'JOB ReminderJob.sendDue',
    before: { runs: 30, statementsPerRun: 30, databaseMs: 70, responseMs: 95 },
    after: { runs: 30, statementsPerRun: 30, databaseMs: 70, responseMs: 95 },
    statements: 'SAME',
    database: ratio(1, 'NEUTRAL'),
    response: ratio(1, 'NEUTRAL'),
    verdict: 'NEUTRAL',
  },
  {
    name: 'GET /owners',
    before: { runs: 30, statementsPerRun: 21, databaseMs: 180, responseMs: 240 },
    after: { runs: 30, statementsPerRun: 2, databaseMs: 60, responseMs: 110 },
    statements: 'FEWER',
    database: ratio(0.3333, 'IMPROVES'),
    response: ratio(0.4583, 'IMPROVES'),
    verdict: 'IMPROVES',
  },
  {
    name: 'GET /vets.html',
    before: { runs: 12, statementsPerRun: 3, databaseMs: 9, responseMs: 15 },
    after: { runs: 12, statementsPerRun: 3, databaseMs: 9, responseMs: 15 },
    statements: 'SAME',
  },
];

export function versionsOf(project: MockProject): ApplicationVersion[] {
  return project.id === 1 ? petclinic : [];
}

/** The mock knows one pair, 1.4.0 against 1.5.0; any other pair has the runs of its versions and no works. */
export function comparisonOf(
  project: MockProject,
  before: string,
  after: string,
  source: Source,
): VersionComparison {
  const side = (version: string) => {
    const found = versionsOf(project).find((v) => v.version === version && v.source === source);
    return {
      version,
      runs: found?.runs ?? 0,
      firstRunAt: found?.firstRunAt ?? null,
      lastRunAt: found?.lastRunAt ?? null,
    };
  };
  const known = project.id === 1 && source === 'TESTS' && before === '1.4.0' && after === '1.5.0';
  return {
    evidence: source === 'TESTS' ? 'TWO_TEST_RUNS' : 'MEASURED_IN_USE',
    before: side(before),
    after: side(after),
    minimumRuns: 20,
    works: known ? works : [],
  };
}
