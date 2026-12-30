import { workKinds, type WorkKind } from '@/entities/project';
import type { EndpointAnalytics, EndpointTimes } from '@/shared/api/types';
import { endpointsByProject, resultNumbers, type MockProject } from './data';
import { db } from './db';

interface MockTimes {
  requests: number;
  /** Null: an older collector, which does not send the response time. */
  application: number | null;
  database: number;
  p95: number;
  min: number;
  max: number;
  queries: number;
  isNew?: boolean;
  growth?: number;
}

/** Background work of the second project (ADR 0086). */
const background: Record<string, MockTimes> = {
  'JOB VisitReminderJob.send': {
    requests: 48,
    application: 260,
    database: 940,
    p95: 2300,
    min: 610,
    max: 2480,
    queries: 121,
    growth: 2.4,
  },
  'KAFKA PaymentListener.onPaid': {
    requests: 310,
    application: 12,
    database: 18,
    p95: 52,
    min: 9,
    max: 96,
    queries: 3,
    isNew: true,
  },
  'ACTIVITY ReminderWorkflow/LoadVisits': {
    requests: 180,
    application: 24,
    database: 61,
    p95: 210,
    min: 18,
    max: 480,
    queries: 2,
  },
  'ASYNC AuditLog.write': { requests: 640, application: 1, database: 2, p95: 6, min: 1, max: 24, queries: 1 },
  'OTHER ReportThread.run': {
    requests: 24,
    application: null,
    database: 130,
    p95: 0,
    min: 0,
    max: 0,
    queries: 12,
  },
};

/** Request times of Spring PetClinic: the numbers of the approved mockup (docs/ux/mockups/live-page). */
const petclinic: Record<string, MockTimes> = {
  'GET /owners': {
    requests: 48_210,
    application: 56,
    database: 356,
    p95: 690,
    min: 38,
    max: 2140,
    queries: 21,
  },
  'GET /owners/{ownerId}': {
    requests: 20_140,
    application: 42,
    database: 96,
    p95: 240,
    min: 21,
    max: 610,
    queries: 14,
  },
  'GET /vets.html': {
    requests: 11_060,
    application: 25,
    database: 71,
    p95: 160,
    min: 18,
    max: 420,
    queries: 13,
  },
  'POST /owners/{ownerId}/edit': {
    requests: 940,
    application: 32,
    database: 52,
    p95: 150,
    min: 24,
    max: 380,
    queries: 12,
  },
  'GET /owners/{ownerId}/pets/new': {
    requests: 1310,
    application: 22,
    database: 9,
    p95: 58,
    min: 11,
    max: 120,
    queries: 2,
  },
  'GET /oups': { requests: 620, application: 4, database: 0, p95: 9, min: 2, max: 31, queries: 0 },
};

function timesOf(projectId: number): [string, MockTimes][] {
  if (projectId === 1) return Object.entries(petclinic);
  const http = (endpointsByProject[projectId] ?? []).map((name, i): [string, MockTimes] => [
    name,
    {
      requests: 1200 - i * 350,
      application: 30 - i * 8,
      database: 46 - i * 13,
      p95: 190 - i * 50,
      min: 20 - i * 6,
      max: 420 - i * 110,
      queries: 4 - i,
    },
  ]);
  return projectId === 2 ? [...http, ...Object.entries(background)] : http;
}

/** Share of all requests in a period, its times against the mean, and its length. */
const PERIODS = {
  '5m': { share: 0.0004, factor: 0.94, minutes: 5 },
  '1h': { share: 0.0045, factor: 0.97, minutes: 60 },
  '24h': { share: 0.0382, factor: 1.03, minutes: 24 * 60 },
  '7d': { share: 0.21, factor: 1.06, minutes: 7 * 24 * 60 },
  all: { share: 1, factor: 1, minutes: 26 * 24 * 60 },
} as const;
const SOURCES = { ALL: [1, 1], APPLICATION: [0.86, 0.97], TESTS: [0.14, 1.18] } as const;
const SHAPE = [0.82, 0.86, 0.84, 0.95, 1.02, 0.98, 1.1, 1.22, 1.12, 1.06, 1.08, 0.95];

const round = (value: number) => Math.round(value * 1000) / 1000;

function findings(projectId: number, name: string): Pick<EndpointTimes, 'problems' | 'suggestions'> {
  const problems = db.problems.filter(
    (p) => p.projectId === projectId && p.endpoint === name && p.status === 'OPEN',
  );
  const ids = problems.map((p) => p.id);
  return {
    problems: problems.map(({ id, type, title }) => ({ id, type, title })),
    suggestions: db.suggestions
      .filter((s) => ids.includes(s.problemId) && s.status !== 'REJECTED' && !s.mergedIntoId)
      .map((s) => {
        const runs = db.verifications
          .filter((v) => v.suggestionId === s.id)
          .sort((a, b) => b.requestedAt.localeCompare(a.requestedAt));
        const done = runs.find((v) => v.status === 'DONE');
        const n = done ? resultNumbers[done.id] : undefined;
        return {
          id: s.id,
          problemId: s.problemId,
          title: s.title,
          verdict: done?.verdict ?? null,
          speedup: n ? Math.round((n.before / n.after) * 10) / 10 : null,
          lastVerificationId: runs[0]?.id ?? null,
        };
      }),
  };
}

export const isPeriod = (value: string): value is keyof typeof PERIODS => value in PERIODS;
const kindOf = (name: string): EndpointTimes['kind'] => {
  const word = name.split(' ')[0] ?? '';
  if (['KAFKA', 'RABBIT', 'JMS'].includes(word)) return 'LISTENER';
  return (['ACTIVITY', 'JOB', 'ASYNC', 'OTHER'] as const).find((k) => k === word) ?? 'HTTP';
};

export const isKind = (value: string): value is WorkKind => workKinds.some((k) => k === value);
export const isSource = (value: string): value is keyof typeof SOURCES => value in SOURCES;

/** Response of getEndpointAnalytics (ADR 0076) for a mock project. */
export function analyticsOf(
  project: MockProject,
  period: keyof typeof PERIODS,
  source: keyof typeof SOURCES,
  kind: WorkKind,
  endpoint: string | null,
): EndpointAnalytics {
  const { share, factor, minutes } = PERIODS[period];
  const [sourceShare, sourceFactor] = SOURCES[source];
  const time = factor * sourceFactor;
  const to = Date.now();
  const from =
    period === 'all' && project.firstQueryAt ? Date.parse(project.firstQueryAt) : to - minutes * 60_000;
  const stepSeconds = Math.max(1, Math.ceil((to - from) / 1000 / SHAPE.length));
  const received = project.queries > 0;
  const endpoints = (received ? timesOf(project.id) : [])
    .filter(([name]) => (!endpoint || name === endpoint) && (kind === 'ALL' || kindOf(name) === kind))
    .map(([name, t]): EndpointTimes => {
      const requests = Math.max(1, Math.round(t.requests * share * sourceShare));
      const measured = t.application !== null;
      return {
        name,
        kind: kindOf(name),
        lastRequestAt: new Date(to - 20_000 - t.min * 9_000).toISOString(),
        requests,
        measuredRequests: measured ? requests : 0,
        failedRequests: /^(POST|KAFKA|ACTIVITY) /.test(name) ? Math.round(requests * 0.004) : 0,
        meanResponseMs: measured ? round((t.application! + t.database) * time) : null,
        p95ResponseMs: measured ? round(t.p95 * time) : null,
        minResponseMs: measured ? t.min : null,
        maxResponseMs: measured ? round(t.max * time) : null,
        meanDatabaseMs: round(t.database * time),
        totalDatabaseMs: round(t.database * time * requests),
        queriesPerRequest: t.queries,
        isNew: t.isNew ?? false,
        databaseGrowth: t.growth ?? null,
        ...findings(project.id, name),
      };
    })
    .sort((a, b) => (b.meanResponseMs ?? b.meanDatabaseMs) - (a.meanResponseMs ?? a.meanDatabaseMs));
  const requests = endpoints.reduce((sum, e) => sum + e.requests, 0);
  const measuredRequests = endpoints.reduce((sum, e) => sum + e.measuredRequests, 0);
  const mean = (value: (e: EndpointTimes) => number) =>
    endpoints.reduce((sum, e) => sum + value(e) * e.requests, 0) / (requests || 1);
  const database = mean((e) => e.meanDatabaseMs);
  const p95 = mean((e) => e.p95ResponseMs ?? 0);
  const application = mean((e) => (e.meanResponseMs ?? e.meanDatabaseMs) - e.meanDatabaseMs);
  const known = requests > 0;
  return {
    startAt: new Date(from).toISOString(),
    endAt: new Date(to).toISOString(),
    firstRequestAt: received ? project.firstQueryAt : null,
    requests,
    measuredRequests,
    meanResponseMs: measuredRequests > 0 ? round(database + application) : null,
    meanDatabaseMs: known ? round(database) : null,
    stepSeconds,
    series: known
      ? SHAPE.map((s, i) => ({
          startAt: new Date(from + i * stepSeconds * 1000).toISOString(),
          requests: Math.max(1, Math.round(requests / SHAPE.length)),
          meanResponseMs: measuredRequests > 0 ? round(database * s + application) : null,
          p95ResponseMs: measuredRequests > 0 ? round(p95 * s) : null,
          meanDatabaseMs: round(database * s),
        }))
      : [],
    endpoints,
  };
}
