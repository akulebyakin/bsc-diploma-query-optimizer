import type { RecordedRun, RunQueries } from '@/shared/api/types';
import { analyticsOf } from './analytics';
import type { MockProject } from './data';

/** One query of an endpoint: SQL, place, executions per run, share of the database time, rows, share of the runs. */
type MockQuery = [sql: string, place: string, executions: number, time: number, rows?: number, runs?: number];

const OWNER = 'select o.id, o.first_name, o.last_name, o.address from owners o where o.id = ?';
const PETS = 'select p.id, p.name, p.birth_date, p.type_id from pets p where p.owner_id = ?';
const VISITS = 'select v.id, v.visit_date, v.description from visits v where v.pet_id in (?)';
const TYPES = 'select t.id, t.name from types t order by t.name';

/** Example queries whose numbers add up to those of the mock analytics; other endpoints get their one main query. */
const QUERIES: Record<string, MockQuery[]> = {
  'GET /owners': [
    [
      'select count(*) from owners o where o.last_name like ?',
      'OwnerController.findPaginated:121',
      1,
      0.2,
      1,
    ],
    [
      'select o.id, o.last_name from owners o where o.last_name like ? limit ?',
      'OwnerController.findPaginated:121',
      1,
      0.26,
      5,
    ],
    [PETS, 'OwnerController.findPaginated:121', 8, 0.16, 2],
    [
      'select v.id, v.visit_date from visits v where v.pet_id = ?',
      'OwnerController.findPaginated:121',
      11,
      0.38,
      2,
    ],
  ],
  'GET /owners/{ownerId}': [
    [OWNER, 'OwnerController.showOwner:171', 1, 0.04, 1],
    [PETS, 'OwnerController.showOwner:171', 11, 0.26, 2],
    [TYPES, 'OwnerController.showOwner:171', 1, 0.03, 6],
    [VISITS, 'OwnerController.showOwner:171', 1, 0.67, 24],
    ['select v.id, v.last_name from vets v where v.id = ?', 'VisitView.vetName:52', 1, 0.03, 1, 0.12],
  ],
  'GET /vets.html': [
    ['select v.id, v.first_name, v.last_name from vets v', 'VetController.findPaginated:63', 1, 0.2, 6],
    [
      'select s.id, s.name from vet_specialties vs join specialties s on s.id = vs.specialty_id where vs.vet_id = ?',
      'Vet.getSpecialties:58',
      12,
      0.8,
      1,
    ],
  ],
  'KAFKA PaymentListener.onPaid': [
    ['select o.id, o.status from orders o where o.id = ?', 'PaymentListener.onPaid:41', 1, 0.16, 1],
    ['insert into payments (order_id, amount, paid_at) values (?, ?, ?)', 'PaymentService.store:66', 1, 0.22],
    ['update orders set status = ? where id = ?', 'PaymentService.store:71', 1, 0.62],
  ],
  'ACTIVITY ReminderWorkflow/LoadVisits': [
    [
      'select v.id, v.pet_id, v.visit_date from visits v where v.visit_date between ? and ?',
      'LoadVisitsActivity.load:28',
      1,
      0.9,
      42,
    ],
    ['select t.id, t.name from types t order by t.name', 'LoadVisitsActivity.load:31', 1, 0.1, 6],
  ],
  'ASYNC AuditLog.write': [
    ['insert into audit_log (actor, action, at) values (?, ?, ?)', 'AuditLog.write:19', 1, 1],
  ],
  'JOB VisitReminderJob.send': [
    ['select v.id, v.pet_id from visits v where v.visit_date = ?', 'VisitReminderJob.send:37', 1, 0.1, 60],
    [PETS, 'VisitReminderJob.send:40', 60, 0.45, 1],
    ['update visits set reminded_at = ? where id = ?', 'VisitReminderJob.send:46', 60, 0.45],
  ],
};

const round = (value: number) => Math.round(value * 1000) / 1000;
const START = 0.07;

/** One run drawn from the queries: the application's time is spread before, between and after them. */
function runOf(
  choice: RecordedRun['choice'],
  queries: MockQuery[],
  { response, database }: { response: number | null; database: number },
): RecordedRun {
  const total = queries.reduce((sum, q) => sum + q[3], 0);
  const length = response ?? database;
  const application = length - database;
  let at = response === null ? 0 : application * START * 3;
  const pause = (application * (1 - START * 6)) / Math.max(1, queries.length);
  return {
    choice,
    startedAt: new Date(Date.now() - (choice === 'TYPICAL' ? 4 : 190) * 60_000).toISOString(),
    durationMs: response === null ? null : round(length),
    omittedQueries: 0,
    queries: queries.map(([query, placeInCode, executions, share, rows]) => {
      const time = (database * share) / total;
      const each = time / executions;
      const gap = executions > 1 ? pause / executions : 0;
      const bars = Array.from({ length: executions }, (_, i) => {
        const start = at + i * (each + gap);
        return { startMs: round(start), endMs: round(start + each) };
      });
      at += time + pause;
      return { query, placeInCode, executions, durationMs: round(time), rowsRead: rows ?? null, bars };
    }),
  };
}

/** The queries of an endpoint; `queriesPerRequest` of its times gives the main query of the others. */
export const mockQueriesOf = (endpoint: string, queriesPerRequest: number): MockQuery[] =>
  QUERIES[endpoint] ??
  (queriesPerRequest === 0 ? [] : [[OWNER, 'OwnerController.findOwner:68', queriesPerRequest, 1, 1]]);

/** Response of getRunQueries (ADR 0101) for a mock project. */
export function runQueriesOf(
  project: MockProject,
  endpoint: string,
  period: Parameters<typeof analyticsOf>[1],
  source: Parameters<typeof analyticsOf>[2],
): RunQueries {
  const [times] = analyticsOf(project, period, source, 'ALL', endpoint).endpoints;
  if (!times) return { runs: 0, average: [], omittedQueries: 0, recorded: [], latest: [] };
  const queries = mockQueriesOf(endpoint, times.queriesPerRequest);
  const always = queries.filter((q) => q[5] === undefined);
  const mean = { response: times.meanResponseMs ?? null, database: times.meanDatabaseMs };
  const factor = mean.response && times.maxResponseMs ? times.maxResponseMs / mean.response : 1;
  return {
    runs: Math.min(500, times.requests),
    omittedQueries: 0,
    average: queries.map(([query, placeInCode, executions, share, rows, runs = 1]) => ({
      query,
      placeInCode,
      shareOfRuns: runs,
      executions,
      durationMs: round(mean.database * share * runs),
      rowsRead: rows ?? null,
    })),
    latest: Array.from({ length: Math.min(10, times.requests) }, (_, i) => {
      const factor = 0.9 + ((i * 7) % 10) / 40;
      return {
        startedAt: new Date(Date.parse(times.lastRequestAt ?? '') - i * 47_000).toISOString(),
        durationMs: mean.response === null ? null : round(mean.response * factor),
        databaseMs: round(mean.database * factor),
        queries: Math.round(times.queriesPerRequest),
      };
    }),
    recorded: [
      runOf('TYPICAL', always, mean),
      runOf('SLOWEST', queries, {
        response: mean.response === null ? null : mean.response * factor,
        database: mean.database * factor,
      }),
    ],
  };
}
