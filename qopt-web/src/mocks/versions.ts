import type {
  ApplicationVersion,
  ComparedWork,
  TestedVersions,
  TimeRatio,
  VersionComparison,
  VersionTest,
  VersionTests,
} from '@/shared/api/types';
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
    before: {
      runs: 30,
      statementsPerRun: 21,
      databaseMs: 180,
      responseMs: 240,
      heldMedianMs: 230,
      heldMaxMs: 410,
    },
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

const testedAt = '2026-11-26T14:05:00Z';

const test = (
  measure: string,
  scenario: string,
  outcome: VersionTest['outcome'],
  [statementsBefore, databaseBefore, responseBefore]: [number, number, number],
  [statementsAfter, databaseAfter, responseAfter]: [number, number, number],
  patch: Partial<VersionTest> = {},
): VersionTest => {
  const value = Math.round((responseAfter / responseBefore) * 10_000) / 10_000;
  return {
    measure,
    scenario,
    testedAt,
    outcome,
    before: {
      runs: 30,
      statementsPerRun: statementsBefore,
      databaseMs: databaseBefore,
      responseMs: responseBefore,
    },
    after: {
      runs: 30,
      statementsPerRun: statementsAfter,
      databaseMs: databaseAfter,
      responseMs: responseAfter,
    },
    time: { ratio: value, ciLower: value * 0.98, ciUpper: value * 1.02 },
    differentFields: [],
    notCompared: [],
    changedStatements: [],
    ...patch,
  };
};

const VISITS =
  'select v.id, v.visit_date, v.description from visits v where v.pet_id = ? order by v.visit_date';

/** The same change as above, tested under equal conditions. */
const tests: VersionTest[] = [
  test('GET /owners/{ownerId}/pets/new', 'Form of a new pet', 'DIFFERENT_RESULT', [6, 22, 30], [2, 6, 12], {
    differentFields: ['response types[].name'],
    changedStatements: [{ sql: 'select t.id, t.name from types t order by t.name', before: 5, after: 1 }],
  }),
  test('GET /owners/{ownerId}', 'Owner with ten pets', 'SLOWER', [5, 20, 40], [14, 48, 72], {
    changedStatements: [{ sql: VISITS, before: 1, after: 10 }],
  }),
  test('JOB ReminderJob.sendDue', '30 due reminders', 'NO_DIFFERENCE', [30, 70, 95], [30, 70, 95]),
  test('GET /owners', 'All owners', 'FASTER', [21, 180, 240], [2, 60, 110], {
    changedStatements: [{ sql: VISITS, before: 20, after: 1 }],
  }),
];

export function testedVersionsOf(project: MockProject): TestedVersions[] {
  return project.id === 1
    ? [{ before: '1.4.0', after: '1.5.0', scenarios: tests.length, lastTestedAt: testedAt }]
    : [];
}

export function versionTestsOf(project: MockProject, before: string, after: string): VersionTests {
  const known = project.id === 1 && before === '1.4.0' && after === '1.5.0';
  return {
    evidence: 'VERIFIED_IN_A_TEST',
    before,
    after,
    tests: known ? tests : [],
    notTested: known ? ['KAFKA VisitListener.onVisit', 'POST /owners/{ownerId}/edit'] : [],
  };
}
