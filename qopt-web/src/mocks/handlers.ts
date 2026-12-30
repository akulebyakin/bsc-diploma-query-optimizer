/**
 * Mock server for docs/api/openapi.yaml. It enforces the same rules the platform will: roles of UX spec
 * 3.3, validation rules of 5.11, status transitions of docs/database. Used in development, unit tests, end-to-end
 * tests and the static demo. Sign-in and sign-out are outside the API (ADR 0019); the demo stands in for them with
 * src/mocks/identity.ts.
 */
import { delay, http, HttpResponse, type DefaultBodyType } from 'msw';
import type {
  AddWorkflowRequest,
  AddMemberRequest,
  AddUserRequest,
  AgentKey,
  CreateAgentKeyRequest,
  AnalysisSummary,
  AssistantModelRequest,
  AssistantSettings,
  ConnectionState,
  ConnectionStatus,
  VersionList,
  VersionTestList,
  CurrentUser,
  Profile,
  ProfileUpdate,
  AddPlannedFixRequest,
  ApplicationUrlRequest,
  CodeChangedRequest,
  CodePlace,
  ConnectRepositoryRequest,
  CreatePullRequestRequest,
  DecisionRequest,
  FixPlan,
  PlannedFix,
  ProjectRepository,
  PullRequest,
  LiveIngest,
  ProblemDetail,
  ProblemType,
  ProblemSummary,
  ProjectMember,
  Role,
  StartVerificationRequest,
  CreateScenarioRequest,
  ScenarioVersion,
  Snapshot,
  SnapshotUpload,
  Suggestion,
  TopQuery,
  SuggestionSummary,
  User,
  UserPatch,
  UserRolesRequest,
  Verification,
  VerificationPatch,
  VerificationResult,
  VerificationSummary,
  WontFixRequest,
} from '@/shared/api/types';
import { fixTitles } from './fix-titles';
import type { ProblemBody } from '@/shared/api/errors';
import {
  conditions,
  endpointsByProject,
  measurementsFor,
  queriesOf,
  percentile,
  resultNumbers,
  type MockProject,
  type MockUser,
  type MockVerification,
} from './data';
import { analyticsOf, isKind, isPeriod, isSource } from './analytics';
import { isOrigin, isQuerySort, queryStatisticsOf } from './query-statistics';
import { runQueriesOf } from './run-queries';
import problemTypes from './problem-types.json';
import { comparisonOf, testedVersionsOf, versionsOf, versionTestsOf } from './versions';
import { db, nextId, SESSION_KEY } from './db';

/** Set to "problems" (sessionStorage) to make the problem list fail with 500: used by the ERR-11 end-to-end test. */
const FAIL_KEY = 'qopt.mock.fail';

const api = (path: string) => `*/api/v1${path}`;

const DEMO_ASSISTANT = 'the assistant is unavailable in the static demo';

function problem(status: number, body: ProblemBody) {
  return HttpResponse.json({ type: 'about:blank', status, ...body } as DefaultBodyType, {
    status,
    headers: { 'Content-Type': 'application/problem+json' },
  });
}

function demoAssistantSettings(): AssistantSettings {
  const none = (slot: 'PRIMARY' | 'FALLBACK') => ({
    slot,
    source: 'NONE' as const,
    provider: null,
    baseUrl: null,
    model: null,
    keySet: false,
    keyHint: null,
    keyUnreadable: false,
    reasoningEffort: null,
    inputUsdPerMillion: null,
    outputUsdPerMillion: null,
    updatedAt: null,
  });
  return {
    enabled: false,
    keysCanBeStored: false,
    models: [none('PRIMARY'), none('FALLBACK')],
    providers: [
      { code: 'OPENAI', name: 'OpenAI', baseUrl: 'https://api.openai.com/v1' },
      {
        code: 'GEMINI',
        name: 'Google Gemini',
        baseUrl: 'https://generativelanguage.googleapis.com/v1beta/openai',
      },
      { code: 'ANTHROPIC', name: 'Anthropic Claude', baseUrl: 'https://api.anthropic.com/v1' },
      { code: 'OPENROUTER', name: 'OpenRouter', baseUrl: 'https://openrouter.ai/api/v1' },
      { code: 'CUSTOM', name: 'Other OpenAI-compatible server', baseUrl: null },
    ],
  };
}

async function latency() {
  if (import.meta.env.MODE !== 'test') await delay(Math.round(180 + Math.random() * 260));
}

function currentUser(): MockUser | undefined {
  const id = Number(sessionStorage.getItem(SESSION_KEY));
  return db.users.find((u) => u.id === id && u.active);
}

function toCurrentUser(u: MockUser): CurrentUser {
  return {
    id: u.id,
    displayName: u.displayName,
    email: u.email,
    roles: u.roles,
    lastProjectId: projectsOf(u)[0]?.id ?? null,
  };
}

/** The projects a user may open: own ones, those they are a member of, and all for an administrator (ADR 0073). */
function projectsOf(u: MockUser): MockProject[] {
  return db.projects.filter((p) => canManage(p, u) || p.members.some((m) => m.userId === u.id));
}

function canManage(p: MockProject, u: MockUser): boolean {
  return p.ownerId === u.id || u.roles.includes('ADMINISTRATOR');
}

/** The project with this id if the user may open it; unknown and foreign ids look the same (404). */
function openProject(u: MockUser, id: unknown): MockProject | undefined {
  return projectsOf(u).find((p) => p.id === Number(id));
}

/** A problem, suggestion or verification if the user may open its project. */
function ofOpenProject<T extends { projectId: number }>(u: MockUser, part: T | undefined): T | undefined {
  return part && openProject(u, part.projectId) ? part : undefined;
}

type Guard = { user: MockUser; error?: undefined } | { user?: undefined; error: Response };

function requireUser(...roles: Role[]): Guard {
  const user = currentUser();
  if (!user) return { error: problem(401, { code: 'UNAUTHENTICATED' }) };
  if (roles.length && !roles.some((r) => user.roles.includes(r)))
    return { error: problem(403, { code: 'FORBIDDEN' }) };
  return { user };
}

// Database copies (ADR 0078): the limits of the API and the dumps an operator put into the server folder.
const MAX_UPLOAD_BYTES = 2 * 1024 ** 3;
const PART_BYTES = 8 * 1024 ** 2;
const serverFolderFiles = [
  { fileName: 'visits-copy.dump', sizeBytes: 412_000_000 },
  { fileName: 'petclinic-copy.dump', sizeBytes: 858_993_459 },
];

function addSnapshot(projectId: number, snapshot: Snapshot) {
  db.snapshots[projectId] = [snapshot, ...(db.snapshots[projectId] ?? [])];
  const project = db.projects.find((p) => p.id === projectId);
  if (project) project.hasSnapshot = true;
}

const uploadBody = ({ id, fileName, sizeBytes, offset, partBytes }: SnapshotUpload): SnapshotUpload => ({
  id,
  fileName,
  sizeBytes,
  offset,
  partBytes,
});

/**
 * Optional `page` and `size` of the growing lists (ADR 0021): page from 0, size 1 to 200, default 50. Answers the
 * slice and the `page` object, or a 422 for values out of range.
 */
function paginate<T>(request: Request, all: T[]) {
  const url = new URL(request.url);
  const read = (name: string, fallback: number) => {
    const raw = url.searchParams.get(name);
    return raw === null ? fallback : Number(raw);
  };
  const page = read('page', 0);
  const size = read('size', 50);
  const fieldErrors = [
    ...(Number.isInteger(page) && page >= 0 ? [] : [{ field: 'page', code: 'OUT_OF_RANGE' as const }]),
    ...(Number.isInteger(size) && size >= 1 && size <= 200
      ? []
      : [{ field: 'size', code: 'OUT_OF_RANGE' as const }]),
  ];
  if (fieldErrors.length) return { error: problem(422, { code: 'VALIDATION_FAILED', fieldErrors }) };
  return {
    items: all.slice(page * size, page * size + size),
    page: { number: page, size, totalElements: all.length, totalPages: Math.ceil(all.length / size) },
  };
}

async function readJson(request: Request): Promise<unknown> {
  try {
    return await request.json();
  } catch {
    return undefined;
  }
}

const maskEmail = (email: string) => `${email.slice(0, 1)}***@${email.split('@')[1] ?? ''}`;

/** Masked name as the database function mask_full_name writes it: "Nina van New" -> "N. v. N.". */
function maskName(fullName: string): string {
  return fullName
    .trim()
    .split(/\s+/)
    .map((p) => `${p[0] ?? ''}.`)
    .join(' ');
}

function toProfile(u: MockUser): Profile {
  return { id: u.id, fullName: u.fullName, email: u.email, roles: u.roles, lastSignInAt: u.lastSignInAt };
}

function toUser(u: MockUser, viewer: MockUser): User {
  return {
    id: u.id,
    displayName: viewer.roles.includes('ADMINISTRATOR') ? u.fullName : u.displayName,
    email: viewer.roles.includes('ADMINISTRATOR') ? u.email : maskEmail(u.email),
    roles: u.roles,
    active: u.active,
    lastSignInAt: u.lastSignInAt,
  };
}

function lastVerification(suggestionId: number): MockVerification | undefined {
  return db.verifications
    .filter((v) => v.suggestionId === suggestionId)
    .sort((a, b) => b.requestedAt.localeCompare(a.requestedAt))[0];
}

function lastFinished(suggestionId: number): MockVerification | undefined {
  return db.verifications
    .filter((v) => v.suggestionId === suggestionId && v.status === 'DONE')
    .sort((a, b) => b.requestedAt.localeCompare(a.requestedAt))[0];
}

/** Office-hours curve of one day, so the demo charts look like a real working day (ADR 0062). */
const DAY_SHAPE = [
  120, 96, 80, 72, 70, 84, 130, 210, 320, 380, 360, 340, 300, 330, 360, 350, 310, 280, 240, 200, 170, 150,
  140, 132,
];

/** Executions per part of the period, oldest first, that add up to about `calls` (24 hours: one value per hour). */
export function activityOf(id: number, calls: number, buckets: number): number[] {
  const weights = Array.from({ length: buckets }, (_, i) => {
    const base = buckets === 24 ? (DAY_SHAPE[i] ?? 0) : 260 + ((i * 37 + id) % 7) * 20;
    return base * (0.8 + (((i + 1) * ((id % 13) + 3)) % 9) / 20);
  });
  const total = weights.reduce((a, b) => a + b, 0);
  return weights.map((w) => Math.round((w / total) * calls));
}

const BUCKETS = { '24h': 24, '7d': 7, '30d': 30 } as const;

function medianOf(v: MockVerification | undefined): {
  beforeMedianMs: number | null;
  afterMedianMs: number | null;
} {
  const n = v ? resultNumbers[v.id] : undefined;
  return { beforeMedianMs: n?.before ?? null, afterMedianMs: n?.after ?? null };
}

function speedupOf(v: MockVerification | undefined): number | null {
  const n = v ? resultNumbers[v.id] : undefined;
  return n ? Math.round((n.before / n.after) * 10) / 10 : null;
}

function toSuggestion(id: number): Suggestion | undefined {
  const s = db.suggestions.find((x) => x.id === id);
  if (!s) return undefined;
  const finished = lastFinished(id);
  const running = db.verifications.find(
    (v) => v.suggestionId === id && (v.status === 'QUEUED' || v.status === 'RUNNING'),
  );
  return {
    id: s.id,
    problemId: s.problemId,
    kind: s.kind,
    status: s.status,
    title: s.title,
    change: s.change,
    diff: s.diff,
    expectedEffect: s.expectedEffect,
    changesData: s.changesData,
    history: s.history,
    problemTitle: db.problems.find((p) => p.id === s.problemId)?.title ?? '',
    verdict: finished?.verdict ?? null,
    speedup: speedupOf(finished),
    ...medianOf(finished),
    lastVerificationId: lastVerification(id)?.id ?? null,
    lastTestedAt: finished?.finishedAt ?? null,
    runningVerificationId: running?.id ?? null,
    problemIds: [s.problemId, ...(s.linkedProblemIds ?? []).filter((p) => p !== s.problemId)],
    mergedIntoId: s.mergedIntoId ?? null,
  };
}

function toSummary(s: Suggestion): SuggestionSummary {
  return {
    id: s.id,
    problemId: s.problemId,
    problemTitle: s.problemTitle,
    kind: s.kind,
    status: s.status,
    title: s.title,
    verdict: s.verdict ?? null,
    speedup: s.speedup ?? null,
    beforeMedianMs: s.beforeMedianMs ?? null,
    afterMedianMs: s.afterMedianMs ?? null,
    lastVerificationId: s.lastVerificationId ?? null,
    lastTestedAt: s.lastTestedAt ?? null,
    problemIds: s.problemIds,
  };
}

const slowQuery = (type: ProblemType) =>
  ['FULL_SCAN', 'PAGE_COUNT_SCAN', 'UNBOUNDED_RESULT', 'FK_WITHOUT_INDEX'].includes(type);

/** The fix plan of a project (ADR 0091). The demo has no live traffic, so changed code works at the next look. */
function toFixPlan(projectId: number): FixPlan {
  const fixes = db.fixPlan
    .filter((x) => x.projectId === projectId)
    .flatMap((item): PlannedFix[] => {
      const s = item.suggestionId === null ? undefined : toSuggestion(item.suggestionId);
      const p = db.problems.find((x) => x.id === item.problemId);
      if (!p || (item.suggestionId !== null && !s)) return [];
      const step = stepOf(s, item.codeChangedAt);
      const calls = p.nPlusOne?.repeated ?? (p.measure?.unit === 'TIMES' ? p.measure.value : 1);
      const before = { requests: 40, queriesPerRequest: calls + 3, problemQueriesPerRequest: calls };
      const age = item.codeChangedAt ? Date.now() - Date.parse(item.codeChangedAt) : 0;
      const needed = s?.kind === 'CREATE_INDEX' || (!s && slowQuery(p.type)) ? 5 : 1;
      const time = { before: s?.beforeMedianMs ?? 9.6, after: s?.afterMedianMs ?? 1.2 };
      return [
        {
          id: item.id,
          problemId: p.id,
          problemTitle: p.title,
          title: s?.title ?? fixTitles[p.type],
          suggestion: s ? toSummary(s) : null,
          step,
          change: s?.change ?? p.facts?.find((f) => f.name === 'advice')?.value ?? 'No ready change',
          endpoint: p.endpoint,
          placeInCode: p.placeInCode ?? null,
          runningVerificationId: s?.runningVerificationId ?? null,
          addedAt: item.addedAt,
          codeChangedAt: item.codeChangedAt,
          codeChangedBy: item.codeChangedBy ?? null,
          restartedAt: age > 2000 ? item.codeChangedAt : null,
          mergedPullRequest: item.mergedPullRequest ?? null,
          fixedAt: step === 'DONE' ? item.codeChangedAt : null,
          lostAt: item.lostAt ?? null,
          before: {
            ...before,
            problemQueryMs: time.before,
            ...(p.type === 'HELD_CONNECTION' ? { heldMedianMs: 4200, heldMaxMs: 9100 } : {}),
          },
          after:
            step === 'DONE'
              ? {
                  requests: 12,
                  queriesPerRequest: 4,
                  problemQueriesPerRequest: 1,
                  problemQueryMs: time.after,
                }
              : null,
          now: item.lostAt ? { ...before, problemQueryMs: time.before } : null,
          live: step === 'DONE' ? 'WORKS' : 'WAITING',
          liveSeen: step === 'DONE' ? 12 : age > 2000 ? Math.floor(needed / 2) : 0,
          liveNeeded: needed,
          liveMeasure: p.type === 'HELD_CONNECTION' ? 'CONNECTION' : needed === 5 ? 'TIME' : 'QUERIES',
        },
      ];
    });
  const ready = fixes.filter((f) => !f.codeChangedAt && f.step !== 'REJECTED');
  return {
    fixes,
    instructions: ready.length
      ? [
          'Apply these Query Optimizer (qopt) fixes to this project and run its tests.',
          ...ready.map(
            (f) =>
              `\n## Fix ${f.id}: ${f.title}\n- Change: ${f.change}\n- Tested: ${f.suggestion?.verdict ? 'yes' : 'no'}`,
          ),
        ].join('\n')
      : null,
    repository: db.repositories[projectId]?.repository ?? null,
    applicationUrl: db.applicationUrls[projectId] ?? null,
    pullRequest: pullRequestOf(projectId),
  };
}

const NOT_CONNECTED: ProjectRepository = {
  repository: null,
  baseBranch: null,
  workflowFound: false,
  canBeConnected: true,
  appRegistered: true,
  workflowPullRequestUrl: null,
};

function pullRequestOf(projectId: number): PullRequest | null {
  const row = db.pullRequests[projectId];
  return row ? row.pullRequest : null;
}

/** The demo merges by itself: run, open with checks, merged, two looks each. */
function movePullRequest(projectId: number) {
  const row = db.pullRequests[projectId];
  if (!row || (row.pullRequest.status !== 'RUNNING' && row.pullRequest.status !== 'OPEN')) return;
  const pr = row.pullRequest;
  row.looks += 1;
  if (row.looks < 3) return;
  row.looks = 0;
  if (pr.status === 'RUNNING')
    Object.assign(pr, {
      status: 'OPEN',
      checks: 'RUNNING',
      number: 12,
      url: `https://github.com/${db.repositories[projectId]?.repository}/pull/12`,
    });
  else if (pr.checks === 'RUNNING') pr.checks = 'PASSED';
  else {
    pr.status = 'MERGED';
    for (const x of db.fixPlan)
      if (pr.fixIds.includes(x.id))
        Object.assign(x, {
          codeChangedAt: new Date().toISOString(),
          codeChangedBy: pr.startedBy,
          mergedPullRequest: { number: pr.number, url: pr.url },
        });
  }
}

function stepOf(s: Suggestion | undefined, codeChangedAt: string | null): PlannedFix['step'] {
  if (codeChangedAt) return Date.now() - Date.parse(codeChangedAt) > 4000 ? 'DONE' : 'CHECK_LIVE';
  if (!s) return 'CANNOT_TEST';
  if (s.runningVerificationId) return 'TESTING';
  if (s.status === 'ACCEPTED') return 'CHANGE_CODE';
  if (s.status === 'REJECTED') return 'REJECTED';
  if (s.verdict) return s.verdict === 'IMPROVES' ? 'CHANGE_CODE' : 'NO_EFFECT';
  return s.changesData ? 'CANNOT_TEST' : 'TEST';
}

/** Running verifications advance one run per poll: queued -> 4 steps -> DONE (demo speed). */
function advance(v: MockVerification) {
  if (v.status !== 'QUEUED' && v.status !== 'RUNNING') return;
  const polls = (db.verificationPolls[v.id] ?? 0) + 1;
  db.verificationPolls[v.id] = polls;
  const total = 4 + v.repetitions * 2;
  if (polls <= 1) {
    Object.assign(v, { status: 'QUEUED', queuePosition: 1, step: null, run: null, secondsLeft: 150 });
  } else if (polls < total) {
    const progress = polls - 1;
    const step = Math.min(progress, 3);
    const run = step === 3 ? progress - 2 : null;
    Object.assign(v, {
      status: 'RUNNING',
      queuePosition: null,
      startedAt: v.startedAt ?? new Date().toISOString(),
      step,
      run,
      secondsLeft: Math.max(5, (total - polls) * 6),
    });
  } else {
    Object.assign(v, {
      status: 'DONE',
      step: 4,
      run: null,
      secondsLeft: 0,
      finishedAt: new Date().toISOString(),
      verdict: 'IMPROVES',
    });
    resultNumbers[v.id] = resultNumbers[301] ?? {
      before: 10,
      after: 5,
      cvBefore: 0.04,
      cvAfter: 0.04,
      ratio: 0.5,
      ciLower: 0.48,
      ciUpper: 0.52,
      baselineCv: 0.04,
      qBefore: 2,
      qAfter: 1,
      plans: [],
    };
    const s = db.suggestions.find((x) => x.id === v.suggestionId);
    if (s && s.status === 'UNVERIFIED') {
      s.status = 'VERIFIED';
      s.history.push({
        oldStatus: 'UNVERIFIED',
        newStatus: 'VERIFIED',
        changedAt: v.finishedAt ?? new Date().toISOString(),
        changedBy: v.requestedBy ?? null,
        reason: null,
      });
    }
  }
}

/** What the worker would export after a verification of the suggestion (ADR 0026); shapes only, never values. */
function draftScenario(kind: string, change: string): Record<string, unknown> {
  return {
    schemaVersion: 1,
    name: 'from the last verification',
    snapshot: { file: 'petclinic-2026-11-01.dump' },
    change:
      kind === 'CREATE_INDEX'
        ? {
            kind,
            ddl: change,
            statements: [
              {
                sql: 'select o.id,o.last_name from owners o where o.last_name like ? escape ?',
                shapes: [
                  {
                    index: 1,
                    jdbcType: 'VARCHAR',
                    isNull: false,
                    length: 'UP_TO_8',
                    leadingWildcard: false,
                    trailingWildcard: true,
                  },
                ],
              },
            ],
          }
        : { kind },
    measurement: { warmupRuns: 3, measuredRuns: 10, orderSeed: 4200, latencyMs: 0 },
    synthesis: { seed: 9100, parameterSets: 10 },
    verdict: { neutralLower: 0.95, neutralUpper: 1.05, cvLimit: 0.1 },
  };
}

function toVerification(v: MockVerification): Verification {
  return {
    id: v.id,
    suggestionId: v.suggestionId,
    suggestionTitle: v.suggestionTitle,
    problemId: v.problemId,
    status: v.status,
    requestedAt: v.requestedAt,
    startedAt: v.startedAt ?? null,
    finishedAt: v.finishedAt ?? null,
    requestedBy: v.requestedBy ?? null,
    repetitions: v.repetitions,
    queuePosition: v.queuePosition ?? null,
    step: v.step ?? null,
    run: v.run ?? null,
    secondsLeft: v.secondsLeft ?? null,
    failureReason: v.failureReason ?? null,
    verdict: v.verdict ?? null,
  };
}

/** Same windows as the server (ADR 0060): data within 2 min = LIVE, contact within 3 min = IDLE. */
function connectionOf(p: MockProject): {
  state: ConnectionState;
  lastSeenAt: string | null;
  lastDataAt: string | null;
} {
  const now = Date.now();
  const lastSeenAt = p.streaming ? new Date(now - 20_000).toISOString() : p.lastSeenAt;
  const lastDataAt = p.streaming ? new Date(now - 20_000).toISOString() : p.lastDataAt;
  const since = (iso: string | null) => (iso ? now - Date.parse(iso) : Infinity);
  let state: ConnectionState;
  if (
    since(p.lastRejectedAt) <= 10 * 60_000 &&
    (!lastSeenAt || Date.parse(p.lastRejectedAt!) > Date.parse(lastSeenAt))
  )
    state = 'REJECTED';
  else if (!lastSeenAt) state = 'WAITING';
  else if (since(lastDataAt) <= 2 * 60_000) state = 'LIVE';
  else if (since(lastSeenAt) <= 3 * 60_000) state = 'IDLE';
  else state = 'SILENT';
  return { state, lastSeenAt, lastDataAt };
}

function summaryOf(p: MockProject, viewer: MockUser) {
  const { id, name, queriesLast24h, openProblems, registeredAt, hasSnapshot } = p;
  const { state, lastDataAt } = connectionOf(p);
  return {
    id,
    name,
    queriesLast24h,
    openProblems,
    registeredAt,
    hasSnapshot,
    connection: state,
    lastDataAt,
    canManage: canManage(p, viewer),
  };
}

function membersOf(p: MockProject, viewer: MockUser): ProjectMember[] {
  return [{ userId: p.ownerId, addedAt: p.registeredAt }, ...p.members].flatMap(({ userId, addedAt }) => {
    const u = db.users.find((x) => x.id === userId);
    if (!u) return [];
    const own = u.id === viewer.id;
    return [
      {
        userId,
        displayName: own ? u.fullName : u.displayName,
        email: own ? u.email : maskEmail(u.email),
        owner: userId === p.ownerId,
        addedAt,
      },
    ];
  });
}

function toAgentKey(key: AgentKey & { userId: number }): AgentKey {
  const view: Partial<typeof key> = { ...key };
  delete view.userId;
  return view as AgentKey;
}

/** 43 base64url characters, like a real agent key (random per run, never stored). */
function randomKeyBody(): string {
  const alphabet = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_';
  const bytes = crypto.getRandomValues(new Uint8Array(43));
  return Array.from(bytes, (b) => alphabet[b % 64]).join('');
}

const periodMinutes = { '24h': 60 * 24, '7d': 60 * 24 * 7, '30d': 60 * 24 * 30 } as const;

/** A problem with its suggestions and the findings of its top queries. */
function toProblemDetail(p: (typeof db.problems)[number]): ProblemDetail {
  const suggestions = db.suggestions
    .filter((s) => !s.mergedIntoId && (s.problemId === p.id || (s.linkedProblemIds ?? []).includes(p.id)))
    .map((s) => toSuggestion(s.id))
    .filter((s): s is Suggestion => Boolean(s));
  const topQueries = (p.topQueries ?? []).map(({ perRequest, query, problemId, suggestionId }): TopQuery => {
    const own = db.problems.find((x) => x.id === problemId);
    const fix = suggestionId === undefined ? undefined : toSuggestion(suggestionId);
    return {
      perRequest,
      query,
      ...(own ? { problem: { id: own.id, type: own.type, title: own.title, likelyCause: false } } : {}),
      ...(fix ? { suggestion: toSummary(fix) } : {}),
    };
  });
  return {
    ...p,
    topQueries,
    facts: p.facts ?? [],
    fixTitle: fixTitles[p.type],
    leadProblemId: p.id,
    sameQuery: [],
    suggestions,
    activity: activityOf(p.id, p.calls, 24),
  };
}

function countOpen(projectId: number, by: 1 | -1) {
  const project = db.projects.find((x) => x.id === projectId);
  if (project) project.openProblems += by;
}

export const handlers = [
  // ---- session ----
  http.get(api('/session'), async () => {
    await latency();
    const user = currentUser();
    return user ? HttpResponse.json(toCurrentUser(user)) : new HttpResponse(null, { status: 204 });
  }),
  http.get(api('/profile'), async () => {
    await latency();
    const g = requireUser();
    if (g.error) return g.error;
    return HttpResponse.json(toProfile(g.user));
  }),
  http.patch(api('/profile'), async ({ request }) => {
    await latency();
    const g = requireUser();
    if (g.error) return g.error;
    const body = (await readJson(request)) as Partial<ProfileUpdate> | undefined;
    const fullName = body?.fullName?.trim().replace(/\s+/g, ' ') ?? '';
    if (!fullName || fullName.length > 200)
      return problem(422, {
        code: 'VALIDATION_FAILED',
        fieldErrors: [{ field: 'fullName', code: fullName ? 'FORMAT' : 'REQUIRED' }],
      });
    g.user.fullName = fullName;
    g.user.displayName = maskName(fullName);
    return HttpResponse.json(toProfile(g.user));
  }),

  // ---- agent keys (ADR 0063) ----
  http.get(api('/profile/agent-keys'), async () => {
    await latency();
    const g = requireUser();
    if (g.error) return g.error;
    return HttpResponse.json(
      db.agentKeys
        .filter((k) => k.userId === g.user.id)
        .map(toAgentKey)
        .reverse(),
    );
  }),
  http.post(api('/profile/agent-keys'), async ({ request }) => {
    await latency();
    const g = requireUser();
    if (g.error) return g.error;
    const body = (await readJson(request)) as Partial<CreateAgentKeyRequest> | undefined;
    const name = body?.name?.trim() ?? '';
    const project = openProject(g.user, body?.projectId);
    const fieldErrors = [
      ...(name && name.length <= 100 ? [] : [{ field: 'name', code: name ? 'FORMAT' : 'REQUIRED' } as const]),
      ...(project ? [] : [{ field: 'projectId', code: 'OUT_OF_RANGE' } as const]),
      ...(body?.scope === 'READ' || body?.scope === 'VERIFY'
        ? []
        : [{ field: 'scope', code: 'REQUIRED' } as const]),
    ];
    if (fieldErrors.length || !project) return problem(422, { code: 'VALIDATION_FAILED', fieldErrors });
    const agentKey = `qak_${randomKeyBody()}`;
    const created = new Date();
    const key = {
      userId: g.user.id,
      id: nextId(),
      name,
      projectId: project.id,
      projectName: project.name,
      scope: body!.scope!,
      hint: agentKey.slice(-4),
      status: 'ACTIVE' as const,
      createdAt: created.toISOString(),
      expiresAt: new Date(created.getTime() + 90 * 24 * 3600_000).toISOString(),
      lastUsedAt: null,
      revokedAt: null,
    };
    db.agentKeys.push(key);
    return HttpResponse.json({ key: toAgentKey(key), agentKey }, { status: 201 });
  }),
  http.delete(api('/profile/agent-keys/:keyId'), async ({ params }) => {
    await latency();
    const g = requireUser();
    if (g.error) return g.error;
    const key = db.agentKeys.find((k) => k.id === Number(params.keyId) && k.userId === g.user.id);
    if (!key) return problem(404, { code: 'NOT_FOUND' });
    if (!key.revokedAt) {
      key.revokedAt = new Date().toISOString();
      key.status = 'REVOKED';
    }
    return HttpResponse.json(toAgentKey(key));
  }),

  // ---- projects ----
  http.get(api('/projects'), async () => {
    await latency();
    const g = requireUser();
    if (g.error) return g.error;
    return HttpResponse.json(projectsOf(g.user).map((p) => summaryOf(p, g.user)));
  }),
  http.post(api('/projects'), async ({ request }) => {
    await latency();
    const g = requireUser();
    if (g.error) return g.error;
    const name = ((await request.json()) as { name?: string }).name?.trim() ?? '';
    if (!name)
      return problem(422, { code: 'VALIDATION_FAILED', fieldErrors: [{ field: 'name', code: 'REQUIRED' }] });
    if (name.length > 100)
      return problem(422, { code: 'VALIDATION_FAILED', fieldErrors: [{ field: 'name', code: 'TOO_LONG' }] });
    if (db.projects.some((p) => p.name.toLowerCase() === name.toLowerCase()))
      return problem(409, { code: 'PROJECT_NAME_TAKEN', projectName: name });
    const id = nextId();
    const key = `qopt_${Array.from(crypto.getRandomValues(new Uint8Array(24)), (b) =>
      b.toString(36).padStart(2, '0'),
    )
      .join('')
      .slice(0, 32)}`;
    const created: MockProject = {
      id,
      name,
      ownerId: g.user.id,
      members: [],
      queriesLast24h: 0,
      openProblems: 0,
      registeredAt: new Date().toISOString(),
      hasSnapshot: false,
      tokenHint: key.slice(-4),
      tokenCreatedAt: new Date().toISOString(),
      firstQueryAt: null,
      endpoints: 0,
      queries: 0,
      streaming: false,
      lastSeenAt: null,
      lastDataAt: null,
      lastRejectedAt: null,
      rejectedRequests: 0,
      replacedKeyHint: null,
    };
    db.projects.push(created);
    db.snapshots[id] = [];
    endpointsByProject[id] = [];
    db.connectionPolls[id] = 0;
    return HttpResponse.json(
      {
        project: summaryOf(created, g.user),
        accessKey: key,
        settings: [
          'qopt.enabled=true',
          `qopt.token=${key}`,
          `qopt.collector-url=${location.origin}`,
          'qopt.app-packages=org.springframework.samples.petclinic',
        ],
      },
      { status: 201 },
    );
  }),
  http.get(api('/projects/:projectId'), async ({ params }) => {
    await latency();
    const g = requireUser();
    if (g.error) return g.error;
    const p = openProject(g.user, params.projectId);
    if (!p) return problem(404, { code: 'NOT_FOUND' });
    return HttpResponse.json(summaryOf(p, g.user));
  }),
  http.get(api('/projects/:projectId/connection'), async ({ params }) => {
    await latency();
    const g = requireUser();
    if (g.error) return g.error;
    const p = openProject(g.user, params.projectId);
    if (!p) return problem(404, { code: 'NOT_FOUND' });
    if (p.id in db.connectionPolls) {
      const polls = (db.connectionPolls[p.id] ?? 0) + 1;
      db.connectionPolls[p.id] = polls;
      if (polls >= 3 && !p.firstQueryAt)
        Object.assign(p, {
          firstQueryAt: new Date().toISOString(),
          queries: 1840,
          endpoints: 6,
          queriesLast24h: 1840,
          streaming: true,
        });
    }
    const { state, lastSeenAt, lastDataAt } = connectionOf(p);
    return HttpResponse.json({
      state,
      waitingSince: p.tokenCreatedAt,
      firstQueryAt: p.firstQueryAt,
      queries: p.queries,
      endpoints: p.endpoints,
      tokenHint: p.tokenHint,
      tokenCreatedAt: p.tokenCreatedAt,
      lastSeenAt,
      lastDataAt,
      rejectedRequests: state === 'REJECTED' ? p.rejectedRequests : 0,
      replacedKeyHint: p.replacedKeyHint,
    } satisfies ConnectionStatus);
  }),
  http.get(api('/projects/:projectId/live'), async ({ params }) => {
    await latency();
    const g = requireUser();
    if (g.error) return g.error;
    const p = openProject(g.user, params.projectId);
    if (!p) return problem(404, { code: 'NOT_FOUND' });
    return HttpResponse.json(liveIngestOf(p));
  }),
  http.get(api('/projects/:projectId/live/analytics'), async ({ params, request }) => {
    await latency();
    const g = requireUser();
    if (g.error) return g.error;
    const p = openProject(g.user, params.projectId);
    if (!p) return problem(404, { code: 'NOT_FOUND' });
    const query = new URL(request.url).searchParams;
    const period = query.get('period') ?? 'all';
    const source = query.get('source') ?? 'ALL';
    const kind = query.get('kind') ?? 'ALL';
    if (!isPeriod(period) || !isSource(source) || !isKind(kind))
      return problem(422, { code: 'VALIDATION_FAILED' });
    return HttpResponse.json(analyticsOf(p, period, source, kind, query.get('endpoint')));
  }),
  http.get(api('/projects/:projectId/live/query-statistics'), async ({ params, request }) => {
    await latency();
    const g = requireUser();
    if (g.error) return g.error;
    const p = openProject(g.user, params.projectId);
    if (!p) return problem(404, { code: 'NOT_FOUND' });
    const query = new URL(request.url).searchParams;
    const period = query.get('period') ?? 'all';
    const source = query.get('source') ?? 'ALL';
    const origin = query.get('origin') ?? 'ALL';
    const sort = query.get('sort') ?? 'TIME';
    if (!isPeriod(period) || !isSource(source) || !isOrigin(origin) || !isQuerySort(sort))
      return problem(422, { code: 'VALIDATION_FAILED' });
    return HttpResponse.json(
      queryStatisticsOf(p, period, source, { origin, endpoint: query.get('endpoint'), sort }),
    );
  }),
  http.get(api('/projects/:projectId/live/queries'), async ({ params, request }) => {
    await latency();
    const g = requireUser();
    if (g.error) return g.error;
    const p = openProject(g.user, params.projectId);
    if (!p) return problem(404, { code: 'NOT_FOUND' });
    const query = new URL(request.url).searchParams;
    const endpoint = query.get('endpoint');
    const period = query.get('period') ?? 'all';
    const source = query.get('source') ?? 'ALL';
    if (endpoint === null || !isPeriod(period) || !isSource(source))
      return problem(422, { code: 'VALIDATION_FAILED' });
    return HttpResponse.json(runQueriesOf(p, endpoint, period, source));
  }),
  http.get(api('/projects/:projectId/versions'), async ({ params }) => {
    await latency();
    const g = requireUser();
    if (g.error) return g.error;
    const p = openProject(g.user, params.projectId);
    if (!p) return problem(404, { code: 'NOT_FOUND' });
    return HttpResponse.json({ items: versionsOf(p) } satisfies VersionList);
  }),
  http.get(api('/projects/:projectId/version-comparison'), async ({ params, request }) => {
    await latency();
    const g = requireUser();
    if (g.error) return g.error;
    const p = openProject(g.user, params.projectId);
    if (!p) return problem(404, { code: 'NOT_FOUND' });
    const query = new URL(request.url).searchParams;
    const before = query.get('before');
    const after = query.get('after');
    const source = query.get('source') ?? 'APPLICATION';
    if (!before || !after || (source !== 'APPLICATION' && source !== 'TESTS')) {
      return problem(422, { code: 'VALIDATION_FAILED' });
    }
    return HttpResponse.json(comparisonOf(p, before, after, source));
  }),
  http.get(api('/projects/:projectId/version-tests'), async ({ params }) => {
    await latency();
    const g = requireUser();
    if (g.error) return g.error;
    const p = openProject(g.user, params.projectId);
    if (!p) return problem(404, { code: 'NOT_FOUND' });
    return HttpResponse.json({ items: testedVersionsOf(p) } satisfies VersionTestList);
  }),
  http.get(api('/projects/:projectId/version-tests/result'), async ({ params, request }) => {
    await latency();
    const g = requireUser();
    if (g.error) return g.error;
    const p = openProject(g.user, params.projectId);
    if (!p) return problem(404, { code: 'NOT_FOUND' });
    const query = new URL(request.url).searchParams;
    const before = query.get('before');
    const after = query.get('after');
    if (!before || !after) return problem(422, { code: 'VALIDATION_FAILED' });
    return HttpResponse.json(versionTestsOf(p, before, after));
  }),
  // Server-Sent Events: the demo has no collector, so the stream sends one snapshot and then stays open, quiet.
  http.get(api('/projects/:projectId/live/stream'), ({ params }) => {
    const g = requireUser();
    if (g.error) return g.error;
    const p = openProject(g.user, params.projectId);
    if (!p) return problem(404, { code: 'NOT_FOUND' });
    const snapshot = liveIngestOf(p);
    const body = new ReadableStream<Uint8Array>({
      start(controller) {
        controller.enqueue(
          new TextEncoder().encode(
            `event: snapshot\nid: ${Date.parse(snapshot.generatedAt)}\ndata: ${JSON.stringify(snapshot)}\n\n`,
          ),
        );
      },
    });
    return new HttpResponse(body, {
      headers: { 'Content-Type': 'text/event-stream', 'Cache-Control': 'no-cache, no-store' },
    });
  }),
  http.post(api('/projects/:projectId/access-key'), async ({ params }) => {
    await latency();
    const g = requireUser();
    if (g.error) return g.error;
    const p = openProject(g.user, params.projectId);
    if (!p) return problem(404, { code: 'NOT_FOUND' });
    if (!canManage(p, g.user)) return problem(403, { code: 'FORBIDDEN' });
    const key = `qopt_${Array.from(crypto.getRandomValues(new Uint8Array(24)), (b) =>
      b.toString(36).padStart(2, '0'),
    )
      .join('')
      .slice(0, 32)}`;
    Object.assign(p, {
      replacedKeyHint: p.tokenHint,
      tokenHint: key.slice(-4),
      tokenCreatedAt: new Date().toISOString(),
    });
    return HttpResponse.json(
      {
        project: summaryOf(p, g.user),
        accessKey: key,
        settings: [
          'qopt.enabled=true',
          `qopt.token=${key}`,
          `qopt.collector-url=${location.origin}`,
          'qopt.app-packages=org.springframework.samples.petclinic',
        ],
      },
      { status: 201 },
    );
  }),
  http.get(api('/projects/:projectId/members'), async ({ params }) => {
    await latency();
    const g = requireUser();
    if (g.error) return g.error;
    const p = openProject(g.user, params.projectId);
    if (!p) return problem(404, { code: 'NOT_FOUND' });
    return HttpResponse.json(membersOf(p, g.user));
  }),
  http.post(api('/projects/:projectId/members'), async ({ params, request }) => {
    await latency();
    const g = requireUser();
    if (g.error) return g.error;
    const p = openProject(g.user, params.projectId);
    if (!p) return problem(404, { code: 'NOT_FOUND' });
    if (!canManage(p, g.user)) return problem(403, { code: 'FORBIDDEN' });
    const email = ((await readJson(request)) as Partial<AddMemberRequest> | undefined)?.email?.trim() ?? '';
    const user = db.users.find((u) => u.active && u.email.toLowerCase() === email.toLowerCase());
    if (!user)
      return problem(422, {
        code: 'VALIDATION_FAILED',
        fieldErrors: [{ field: 'email', code: email ? 'FORMAT' : 'REQUIRED' }],
      });
    if (user.id !== p.ownerId && !p.members.some((m) => m.userId === user.id))
      p.members.push({ userId: user.id, addedAt: new Date().toISOString() });
    return HttpResponse.json(
      membersOf(p, g.user).find((m) => m.userId === user.id),
      { status: 201 },
    );
  }),
  http.delete(api('/projects/:projectId/members/:userId'), async ({ params }) => {
    await latency();
    const g = requireUser();
    if (g.error) return g.error;
    const p = openProject(g.user, params.projectId);
    if (!p) return problem(404, { code: 'NOT_FOUND' });
    if (!canManage(p, g.user)) return problem(403, { code: 'FORBIDDEN' });
    const left = p.members.filter((m) => m.userId !== Number(params.userId));
    if (left.length === p.members.length) return problem(404, { code: 'NOT_FOUND' });
    p.members = left;
    return new HttpResponse(null, { status: 204 });
  }),
  http.get(api('/projects/:projectId/endpoints'), async ({ params }) => {
    await latency();
    const g = requireUser();
    if (g.error) return g.error;
    if (!openProject(g.user, params.projectId)) return problem(404, { code: 'NOT_FOUND' });
    return HttpResponse.json(endpointsByProject[Number(params.projectId)] ?? []);
  }),

  // ---- analyses (experiment scripts; the SPA does not call them) ----
  http.post(api('/projects/:projectId/analyses'), async ({ params }) => {
    await latency();
    const g = requireUser('ADMINISTRATOR');
    if (g.error) return g.error;
    const p = openProject(g.user, params.projectId);
    if (!p) return problem(404, { code: 'NOT_FOUND' });
    const requestedAt = new Date().toISOString();
    // The worker would run the detectors asynchronously; the mock records a finished run at once. Its counts are
    // taken from the demo data of the project, not computed.
    const problems = db.problems.filter((x) => x.projectId === p.id);
    const run: AnalysisSummary = {
      id: nextId(),
      projectId: p.id,
      snapshotId: (db.snapshots[p.id] ?? [])[0]?.id ?? null,
      startedAt: requestedAt,
      finishedAt: requestedAt,
      statements: p.queries,
      requests: problems.reduce((sum, x) => sum + x.calls, 0),
      fullScanStatus: p.hasSnapshot ? 'DONE' : 'SKIPPED',
      problemsDetected: problems.length,
    };
    db.analyses[p.id] = run;
    return HttpResponse.json({ projectId: p.id, requestedAt }, { status: 202 });
  }),
  http.get(api('/projects/:projectId/analyses/latest'), async ({ params }) => {
    await latency();
    const g = requireUser();
    if (g.error) return g.error;
    const run = ofOpenProject(g.user, db.analyses[Number(params.projectId)]);
    return run ? HttpResponse.json(run) : problem(404, { code: 'NOT_FOUND' });
  }),

  // ---- problems ----
  // The catalogue of problem types is open to guests (ADR 0084); problem-types.json is the file of the server.
  http.get(api('/problem-types'), () => HttpResponse.json(problemTypes)),
  http.get(api('/projects/:projectId/problems'), async ({ params, request }) => {
    await latency();
    const g = requireUser();
    if (g.error) return g.error;
    if (sessionStorage.getItem(FAIL_KEY) === 'problems')
      return problem(500, { code: 'INTERNAL', reference: '7F3A-21C9' });
    const projectId = Number(params.projectId);
    const p = openProject(g.user, projectId);
    if (!p) return problem(404, { code: 'NOT_FOUND' });
    const url = new URL(request.url);
    const raw = url.searchParams.get('period') ?? '24h';
    const period: keyof typeof periodMinutes = raw === '7d' || raw === '30d' ? raw : '24h';
    const since = Date.now() - periodMinutes[period] * 60_000;
    // The same default as the platform: without a status only open problems come.
    const status = url.searchParams.get('status') ?? 'OPEN';
    const items: ProblemSummary[] = db.problems
      .filter(
        (x) =>
          x.projectId === projectId &&
          (status === 'ALL' || x.status === status) &&
          (x.status !== 'OPEN' ||
            db.fixPlan.some((f) => f.problemId === x.id) ||
            new Date(x.lastDetectedAt).getTime() >= since),
      )
      .map(
        ({
          id,
          type,
          status,
          title,
          summary,
          endpoint,
          measure,
          placeInCode,
          calls,
          shareOfTime,
          totalDurationMs,
          lastDetectedAt,
          wontFix,
        }) => ({
          id,
          type,
          status,
          title,
          summary,
          endpoint,
          measure,
          placeInCode,
          calls,
          shareOfTime,
          totalDurationMs,
          lastDetectedAt,
          wontFix,
          // The demo has one finding per query.
          leadProblemId: id,
          activity: activityOf(id, calls * (BUCKETS[period] === 24 ? 1 : BUCKETS[period]), BUCKETS[period]),
        }),
      );
    // Filtering, search and sorting by the other parameters are done by the client (see the contract).
    const paged = paginate(request, items);
    if (paged.error) return paged.error;
    return HttpResponse.json({
      items: paged.items,
      page: paged.page,
      hasQueries: p.queries > 0 || Boolean(p.firstQueryAt),
      fullScanSkipped: !p.hasSnapshot,
    });
  }),
  http.get(api('/problems/:problemId'), async ({ params }) => {
    await latency();
    const g = requireUser();
    if (g.error) return g.error;
    const p = ofOpenProject(
      g.user,
      db.problems.find((x) => x.id === Number(params.problemId)),
    );
    if (!p) return problem(404, { code: 'NOT_FOUND' });
    return HttpResponse.json(toProblemDetail(p));
  }),
  // The mock has no GitHub: a connected repository "has" every class where Maven would put it.
  http.get(api('/problems/:problemId/code-place'), async ({ params }) => {
    await latency();
    const g = requireUser();
    if (g.error) return g.error;
    const p = ofOpenProject(
      g.user,
      db.problems.find((x) => x.id === Number(params.problemId)),
    );
    if (!p) return problem(404, { code: 'NOT_FOUND' });
    const type = p.placeInCode?.split('.')[0];
    const repository = db.repositories[p.projectId]?.repository;
    const place: CodePlace = { line: type ? 98 : null, url: null };
    if (type && repository) {
      place.url = `https://github.com/${repository}/blob/main/src/main/java/${type}.java#L98`;
      place.target = 'LINE';
    }
    return HttpResponse.json(place);
  }),
  http.put(api('/problems/:problemId/wont-fix'), async ({ params, request }) => {
    await latency();
    const g = requireUser('TECH_LEAD');
    if (g.error) return g.error;
    const p = ofOpenProject(
      g.user,
      db.problems.find((x) => x.id === Number(params.problemId)),
    );
    if (!p) return problem(404, { code: 'NOT_FOUND' });
    const reason = ((await request.json()) as WontFixRequest).reason.trim();
    if (reason.length < 10 || reason.length > 500)
      return problem(422, {
        code: 'VALIDATION_FAILED',
        fieldErrors: [{ field: 'reason', code: reason.length < 10 ? 'TOO_SHORT' : 'TOO_LONG' }],
      });
    if (p.status === 'OPEN') countOpen(p.projectId, -1);
    p.status = 'WONT_FIX';
    db.fixPlan = db.fixPlan.filter((x) => x.problemId !== p.id || x.codeChangedAt);
    p.wontFix = { reason, markedAt: new Date().toISOString(), markedBy: g.user.displayName };
    return HttpResponse.json(toProblemDetail(p));
  }),
  http.delete(api('/problems/:problemId/wont-fix'), async ({ params }) => {
    await latency();
    const g = requireUser('TECH_LEAD');
    if (g.error) return g.error;
    const p = ofOpenProject(
      g.user,
      db.problems.find((x) => x.id === Number(params.problemId)),
    );
    if (!p) return problem(404, { code: 'NOT_FOUND' });
    if (p.status === 'WONT_FIX') {
      countOpen(p.projectId, 1);
      p.status = 'OPEN';
      delete p.wontFix;
    }
    return HttpResponse.json(toProblemDetail(p));
  }),

  // ---- suggestions ----
  http.get(api('/projects/:projectId/suggestions'), async ({ params, request }) => {
    await latency();
    const g = requireUser();
    if (g.error) return g.error;
    if (!openProject(g.user, params.projectId)) return problem(404, { code: 'NOT_FOUND' });
    const list = db.suggestions
      .filter((s) => s.projectId === Number(params.projectId))
      .map((s) => toSuggestion(s.id))
      .filter((s): s is Suggestion => Boolean(s))
      .map(toSummary);
    const paged = paginate(request, list);
    if (paged.error) return paged.error;
    return HttpResponse.json({ items: paged.items, page: paged.page });
  }),
  http.get(api('/suggestions/:suggestionId'), async ({ params }) => {
    await latency();
    const g = requireUser();
    if (g.error) return g.error;
    const row = ofOpenProject(
      g.user,
      db.suggestions.find((x) => x.id === Number(params.suggestionId)),
    );
    const s = row && toSuggestion(row.id);
    return s ? HttpResponse.json(s) : problem(404, { code: 'NOT_FOUND' });
  }),
  http.post(api('/suggestions/:suggestionId/decision'), async ({ params, request }) => {
    await latency();
    const g = requireUser('TECH_LEAD');
    if (g.error) return g.error;
    const s = ofOpenProject(
      g.user,
      db.suggestions.find((x) => x.id === Number(params.suggestionId)),
    );
    if (!s) return problem(404, { code: 'NOT_FOUND' });
    const body = (await request.json()) as DecisionRequest;
    if (body.expectedStatus !== s.status) {
      const last = s.history[s.history.length - 1];
      return problem(409, {
        code: 'DECISION_CONFLICT',
        currentStatus: s.status,
        ...(last?.changedBy ? { decidedBy: last.changedBy } : {}),
        decidedAt: last?.changedAt ?? new Date().toISOString(),
      });
    }
    const reason = body.reason?.trim() ?? '';
    if (reason.length > 500)
      return problem(422, {
        code: 'VALIDATION_FAILED',
        fieldErrors: [{ field: 'reason', code: 'TOO_LONG' }],
      });
    const verdict = lastFinished(s.id)?.verdict;
    let next: Suggestion['status'];
    if (body.decision === 'ACCEPT') {
      if (s.status !== 'VERIFIED' || verdict !== 'IMPROVES')
        return problem(422, { code: 'VALIDATION_FAILED', detail: 'Only IMPROVES can be accepted' });
      next = 'ACCEPTED';
    } else if (body.decision === 'REJECT') {
      if (reason.length < 10)
        return problem(422, {
          code: 'VALIDATION_FAILED',
          fieldErrors: [{ field: 'reason', code: 'TOO_SHORT' }],
        });
      if (s.status === 'ACCEPTED' || s.status === 'REJECTED')
        return problem(422, { code: 'VALIDATION_FAILED' });
      next = 'REJECTED';
    } else {
      if (s.status !== 'ACCEPTED' && s.status !== 'REJECTED')
        return problem(422, { code: 'VALIDATION_FAILED' });
      next = s.status === 'ACCEPTED' ? 'VERIFIED' : lastFinished(s.id) ? 'VERIFIED' : 'UNVERIFIED';
    }
    s.history.push({
      oldStatus: s.status,
      newStatus: next,
      changedAt: new Date().toISOString(),
      changedBy: g.user.displayName,
      reason: reason || null,
    });
    s.status = next;
    return HttpResponse.json(toSuggestion(s.id));
  }),

  // ---- fix plan ----
  http.get(api('/projects/:projectId/fix-plan'), async ({ params }) => {
    await latency();
    const g = requireUser();
    if (g.error) return g.error;
    if (!openProject(g.user, params.projectId)) return problem(404, { code: 'NOT_FOUND' });
    const planned = new Set(db.fixPlan.map((x) => x.suggestionId));
    // the worker runs one test at a time; several runs per look, so that the demo does not wait for minutes
    const next = db.verifications.find(
      (v) => planned.has(v.suggestionId) && (v.status === 'QUEUED' || v.status === 'RUNNING'),
    );
    if (next) for (let i = 0; i < 12; i += 1) advance(next);
    movePullRequest(Number(params.projectId));
    return HttpResponse.json(toFixPlan(Number(params.projectId)));
  }),
  http.post(api('/projects/:projectId/fix-plan/fixes'), async ({ params, request }) => {
    await latency();
    const g = requireUser('DEVELOPER', 'TECH_LEAD', 'DBA');
    if (g.error) return g.error;
    const projectId = Number(params.projectId);
    if (!openProject(g.user, params.projectId)) return problem(404, { code: 'NOT_FOUND' });
    const { suggestionId = null, problemId = null } = (await request.json()) as AddPlannedFixRequest;
    if ((suggestionId === null) === (problemId === null)) return problem(422, { code: 'VALIDATION_FAILED' });
    const s = db.suggestions.find((x) => x.id === suggestionId && x.projectId === projectId);
    const p = db.problems.find((x) => x.id === (s?.problemId ?? problemId) && x.projectId === projectId);
    if (!p || (suggestionId !== null && !s)) return problem(404, { code: 'NOT_FOUND' });
    if (!db.fixPlan.some((x) => x.suggestionId === suggestionId && x.problemId === p.id))
      db.fixPlan.push({
        id: Math.max(0, ...db.fixPlan.map((x) => x.id)) + 1,
        projectId,
        problemId: p.id,
        suggestionId,
        addedAt: new Date().toISOString(),
        codeChangedAt: null,
      });
    return HttpResponse.json(toFixPlan(projectId));
  }),
  http.delete(api('/projects/:projectId/fix-plan/fixes/:fixId'), async ({ params }) => {
    await latency();
    const g = requireUser('DEVELOPER', 'TECH_LEAD', 'DBA');
    if (g.error) return g.error;
    if (!openProject(g.user, params.projectId)) return problem(404, { code: 'NOT_FOUND' });
    db.fixPlan = db.fixPlan.filter((x) => x.id !== Number(params.fixId));
    return HttpResponse.json(toFixPlan(Number(params.projectId)));
  }),
  http.delete(api('/projects/:projectId/fix-plan/fixes/:fixId/code-changed'), async ({ params }) => {
    await latency();
    const g = requireUser('DEVELOPER', 'TECH_LEAD', 'DBA');
    if (g.error) return g.error;
    if (!openProject(g.user, params.projectId)) return problem(404, { code: 'NOT_FOUND' });
    for (const x of db.fixPlan)
      if (x.id === Number(params.fixId))
        Object.assign(x, { codeChangedAt: null, codeChangedBy: null, mergedPullRequest: null });
    return HttpResponse.json(toFixPlan(Number(params.projectId)));
  }),
  http.put(api('/projects/:projectId/fix-plan/application-url'), async ({ params, request }) => {
    await latency();
    const g = requireUser('DEVELOPER', 'TECH_LEAD', 'DBA');
    if (g.error) return g.error;
    if (!openProject(g.user, params.projectId)) return problem(404, { code: 'NOT_FOUND' });
    const { applicationUrl } = (await request.json()) as ApplicationUrlRequest;
    if (applicationUrl && !/^https?:\/\/\S+$/.test(applicationUrl))
      return problem(422, { code: 'VALIDATION_FAILED' });
    db.applicationUrls[Number(params.projectId)] = applicationUrl?.replace(/\/+$/, '') ?? null;
    return HttpResponse.json(toFixPlan(Number(params.projectId)));
  }),
  http.post(api('/projects/:projectId/fix-plan/code-changed'), async ({ params, request }) => {
    await latency();
    const g = requireUser('DEVELOPER', 'TECH_LEAD', 'DBA');
    if (g.error) return g.error;
    if (!openProject(g.user, params.projectId)) return problem(404, { code: 'NOT_FOUND' });
    const { fixIds } = (await request.json()) as CodeChangedRequest;
    const ready = toFixPlan(Number(params.projectId))
      .fixes.filter((f) => f.step !== 'REJECTED' && f.step !== 'CHECK_LIVE' && f.step !== 'DONE')
      .map((f) => f.id);
    if (!fixIds.length || fixIds.some((id) => !ready.includes(id)))
      return problem(422, { code: 'VALIDATION_FAILED' });
    for (const x of db.fixPlan)
      if (fixIds.includes(x.id))
        Object.assign(x, { codeChangedAt: new Date().toISOString(), codeChangedBy: g.user.displayName });
    return HttpResponse.json(toFixPlan(Number(params.projectId)));
  }),
  http.post(api('/projects/:projectId/fix-plan/pull-request'), async ({ params, request }) => {
    await latency();
    const g = requireUser('DEVELOPER', 'TECH_LEAD', 'DBA');
    if (g.error) return g.error;
    if (!openProject(g.user, params.projectId)) return problem(404, { code: 'NOT_FOUND' });
    const projectId = Number(params.projectId);
    const repository = db.repositories[projectId]?.repository;
    const { fixIds } = (await request.json()) as CreatePullRequestRequest;
    const ready = toFixPlan(projectId)
      .fixes.filter((f) => f.step !== 'REJECTED' && f.step !== 'CHECK_LIVE' && f.step !== 'DONE')
      .map((f) => f.id);
    if (!repository || !fixIds.length || fixIds.some((id) => !ready.includes(id)))
      return problem(422, { code: 'VALIDATION_FAILED' });
    const active = db.pullRequests[projectId]?.pullRequest.status;
    if (active !== 'RUNNING' && active !== 'OPEN')
      db.pullRequests[projectId] = {
        looks: 0,
        pullRequest: {
          status: 'RUNNING',
          failure: null,
          checks: 'NONE',
          number: null,
          url: `https://github.com/${repository}/actions/runs/1`,
          startedAt: new Date().toISOString(),
          startedBy: g.user.displayName,
          fixIds,
        },
      };
    return HttpResponse.json(toFixPlan(projectId));
  }),
  http.get(api('/projects/:projectId/repository'), async ({ params }) => {
    await latency();
    const g = requireUser();
    if (g.error) return g.error;
    if (!openProject(g.user, params.projectId)) return problem(404, { code: 'NOT_FOUND' });
    return HttpResponse.json(db.repositories[Number(params.projectId)] ?? NOT_CONNECTED);
  }),
  http.put(api('/projects/:projectId/repository'), async ({ params, request }) => {
    await latency();
    const g = requireUser();
    if (g.error) return g.error;
    const p = openProject(g.user, params.projectId);
    if (!p) return problem(404, { code: 'NOT_FOUND' });
    if (!canManage(p, g.user)) return problem(403, { code: 'FORBIDDEN' });
    const { repository, token } = ((await readJson(request)) ?? {}) as Partial<ConnectRepositoryRequest>;
    const app = db.gitHubSignedIn && (db.repositories[p.id] ?? NOT_CONNECTED).appRegistered;
    const field = !/^[\w-]+\/[\w.-]+$/.test(repository ?? '')
      ? 'repository'
      : !token && !app
        ? 'token'
        : null;
    if (field) return problem(422, { code: 'VALIDATION_FAILED', fieldErrors: [{ field, code: 'FORMAT' }] });
    const connected: ProjectRepository = {
      ...(db.repositories[p.id] ?? NOT_CONNECTED),
      repository: repository!,
      baseBranch: 'main',
      workflowFound: Boolean(token),
    };
    db.repositories[p.id] = connected;
    return HttpResponse.json(connected);
  }),
  http.get(api('/github/callback'), () => requireUser().error ?? HttpResponse.redirect('/', 302)),
  http.post(api('/projects/:projectId/repository/github-app'), async ({ params }) => {
    await latency();
    const g = requireUser();
    if (g.error) return g.error;
    if (!g.user.roles.includes('ADMINISTRATOR')) return problem(403, { code: 'FORBIDDEN' });
    if (!openProject(g.user, params.projectId)) return problem(404, { code: 'NOT_FOUND' });
    return HttpResponse.json({ url: 'https://github.com/settings/apps/new?state=demo', manifest: '{}' });
  }),
  http.post(api('/projects/:projectId/repository/github-sign-in'), async ({ params }) => {
    await latency();
    const g = requireUser();
    if (g.error) return g.error;
    const p = openProject(g.user, params.projectId);
    if (!p) return problem(404, { code: 'NOT_FOUND' });
    if (!canManage(p, g.user)) return problem(403, { code: 'FORBIDDEN' });
    // the demo has no GitHub: the browser stays on the page
    db.gitHubSignedIn = true;
    return HttpResponse.json({ url: `${window.location.href.replace(/#.*/, '')}#github` });
  }),
  http.get(api('/projects/:projectId/repository/choices'), async ({ params }) => {
    await latency();
    const g = requireUser();
    if (g.error) return g.error;
    const p = openProject(g.user, params.projectId);
    if (!p) return problem(404, { code: 'NOT_FOUND' });
    if (!canManage(p, g.user)) return problem(403, { code: 'FORBIDDEN' });
    return HttpResponse.json(
      db.gitHubSignedIn
        ? {
            signedIn: true,
            installationUrl: 'https://github.com/apps/query-optimizer/installations/new',
            repositories: [
              { repository: 'example/petclinic', privateRepository: true },
              { repository: 'example/shop', privateRepository: false },
            ],
          }
        : { signedIn: false, installationUrl: null, repositories: [] },
    );
  }),
  http.post(api('/projects/:projectId/repository/workflow'), async ({ params, request }) => {
    await latency();
    const g = requireUser();
    if (g.error) return g.error;
    const p = openProject(g.user, params.projectId);
    if (!p) return problem(404, { code: 'NOT_FOUND' });
    if (!canManage(p, g.user)) return problem(403, { code: 'FORBIDDEN' });
    const { runnerLabels } = ((await readJson(request)) ?? {}) as Partial<AddWorkflowRequest>;
    const connected = db.repositories[p.id];
    if (!runnerLabels?.length || !connected?.repository) return problem(422, { code: 'VALIDATION_FAILED' });
    connected.workflowPullRequestUrl = `https://github.com/${connected.repository}/pull/11`;
    return HttpResponse.json(connected);
  }),
  http.delete(api('/projects/:projectId/repository'), async ({ params }) => {
    await latency();
    const g = requireUser();
    if (g.error) return g.error;
    const p = openProject(g.user, params.projectId);
    if (!p) return problem(404, { code: 'NOT_FOUND' });
    if (!canManage(p, g.user)) return problem(403, { code: 'FORBIDDEN' });
    db.repositories[p.id] = NOT_CONNECTED;
    return new HttpResponse(null, { status: 204 });
  }),

  // ---- verifications ----
  http.get(api('/suggestions/:suggestionId/verification-options'), async ({ params }) => {
    await latency();
    const g = requireUser();
    if (g.error) return g.error;
    const s = ofOpenProject(
      g.user,
      db.suggestions.find((x) => x.id === Number(params.suggestionId)),
    );
    if (!s) return problem(404, { code: 'NOT_FOUND' });
    const pr = db.problems.find((p) => p.id === s.problemId);
    const endpoint = pr?.endpoint ?? 'the application';
    const calls = pr?.calls ?? 0;
    return HttpResponse.json({
      workloads: [
        { id: `${endpoint}|24h`, label: `Recorded executions of the query, last 24 hours`, requests: calls },
        { id: `${endpoint}|7d`, label: `Recorded executions of the query, last 7 days`, requests: calls * 6 },
        { id: `${endpoint}|1h`, label: `Recorded executions of the query, last hour`, requests: 0 },
      ],
      snapshots: db.snapshots[s.projectId] ?? [],
      defaultRepetitions: 10,
      minRepetitions: 10,
      maxRepetitions: 50,
    });
  }),
  http.post(api('/suggestions/:suggestionId/verifications'), async ({ params, request }) => {
    await latency();
    const g = requireUser('DEVELOPER', 'TECH_LEAD', 'DBA');
    if (g.error) return g.error;
    const s = ofOpenProject(
      g.user,
      db.suggestions.find((x) => x.id === Number(params.suggestionId)),
    );
    if (!s) return problem(404, { code: 'NOT_FOUND' });
    if (s.changesData) return problem(422, { code: 'STATEMENT_CHANGES_DATA' });
    const body = (await request.json()) as StartVerificationRequest;
    const running = db.verifications.find(
      (v) => v.suggestionId === s.id && (v.status === 'QUEUED' || v.status === 'RUNNING'),
    );
    if (running) return problem(409, { code: 'VERIFICATION_RUNNING', runningVerificationId: running.id });
    if (!(db.snapshots[s.projectId] ?? []).length) return problem(422, { code: 'NO_SNAPSHOT' });
    if (body.workloadId.endsWith('|1h')) return problem(422, { code: 'NO_WORKLOAD' });
    const scenario =
      body.scenarioVersionId == null
        ? undefined
        : (db.scenarios[s.id] ?? []).find((x) => x.id === body.scenarioVersionId);
    if (body.scenarioVersionId != null && !scenario)
      return problem(422, {
        code: 'VALIDATION_FAILED',
        fieldErrors: [{ field: 'scenarioVersionId', code: 'FORMAT' }],
      });
    const measurement = scenario?.document.measurement as { measuredRuns?: number } | undefined;
    if (!Number.isInteger(body.repetitions) || body.repetitions < 10 || body.repetitions > 50)
      return problem(422, {
        code: 'VALIDATION_FAILED',
        fieldErrors: [{ field: 'repetitions', code: 'OUT_OF_RANGE' }],
      });
    const v: MockVerification = {
      id: nextId(),
      projectId: s.projectId,
      snapshotId: body.snapshotId,
      suggestionId: s.id,
      suggestionTitle: s.title,
      problemId: s.problemId,
      status: 'QUEUED',
      requestedAt: new Date().toISOString(),
      startedAt: null,
      finishedAt: null,
      requestedBy: g.user.displayName,
      repetitions: scenario ? (measurement?.measuredRuns ?? 10) : body.repetitions,
      queuePosition: 1,
      step: null,
      run: null,
      secondsLeft: 150,
      failureReason: null,
      verdict: null,
      workload: `Recorded executions of the query, last ${body.workloadId.endsWith('|7d') ? '7 days' : '24 hours'}`,
    };
    db.verifications.push(v);
    db.verificationPolls[v.id] = 0;
    return HttpResponse.json(toVerification(v), { status: 201 });
  }),
  http.get(api('/suggestions/:suggestionId/scenarios'), async ({ params }) => {
    await latency();
    const g = requireUser();
    if (g.error) return g.error;
    const s = ofOpenProject(
      g.user,
      db.suggestions.find((x) => x.id === Number(params.suggestionId)),
    );
    if (!s) return problem(404, { code: 'NOT_FOUND' });
    const done = lastFinished(s.id);
    return HttpResponse.json({
      draft: done ? draftScenario(s.kind, s.change) : null,
      draftVerificationId: done ? done.id : null,
      items: db.scenarios[s.id] ?? [],
    });
  }),
  http.post(api('/suggestions/:suggestionId/scenarios'), async ({ params, request }) => {
    await latency();
    const g = requireUser('DEVELOPER', 'TECH_LEAD', 'DBA');
    if (g.error) return g.error;
    const s = ofOpenProject(
      g.user,
      db.suggestions.find((x) => x.id === Number(params.suggestionId)),
    );
    if (!s) return problem(404, { code: 'NOT_FOUND' });
    const body = (await request.json()) as CreateScenarioRequest;
    const change = body.document.change as { kind?: string } | undefined;
    const errors = [
      ...(body.document.schemaVersion === 1 ? [] : ['schemaVersion: must be 1']),
      ...(change?.kind === s.kind
        ? []
        : [`change.kind is ${change?.kind ?? 'missing'} but the suggestion is ${s.kind}`]),
    ];
    if (errors.length) return problem(422, { code: 'INVALID_SCENARIO', scenarioErrors: errors });
    const versions = db.scenarios[s.id] ?? [];
    const version: ScenarioVersion = {
      id: nextId(),
      suggestionId: s.id,
      version: versions.length + 1,
      name: body.name?.trim() ? body.name.trim() : null,
      document: body.document,
      sha256: '0'.repeat(64),
      createdAt: new Date().toISOString(),
      createdBy: g.user.displayName,
    };
    db.scenarios[s.id] = [version, ...versions];
    return HttpResponse.json(version, { status: 201 });
  }),
  http.get(api('/projects/:projectId/verifications'), async ({ params, request }) => {
    await latency();
    const g = requireUser();
    if (g.error) return g.error;
    if (!openProject(g.user, params.projectId)) return problem(404, { code: 'NOT_FOUND' });
    const list: VerificationSummary[] = db.verifications
      .filter((v) => v.projectId === Number(params.projectId))
      .sort((a, b) => b.requestedAt.localeCompare(a.requestedAt))
      .map((v) => ({
        id: v.id,
        suggestionId: v.suggestionId,
        suggestionTitle: v.suggestionTitle,
        status: v.status,
        verdict: v.verdict ?? null,
        requestedBy: v.requestedBy ?? null,
        requestedAt: v.requestedAt,
        durationSeconds:
          v.finishedAt && v.startedAt
            ? Math.round((new Date(v.finishedAt).getTime() - new Date(v.startedAt).getTime()) / 1000)
            : null,
        ...(v.verdict ? { ...medianOf(v), speedup: speedupOf(v) } : {}),
      }));
    const paged = paginate(request, list);
    if (paged.error) return paged.error;
    return HttpResponse.json({ items: paged.items, page: paged.page });
  }),
  http.get(api('/verifications/:verificationId'), async ({ params }) => {
    await latency();
    const g = requireUser();
    if (g.error) return g.error;
    const v = ofOpenProject(
      g.user,
      db.verifications.find((x) => x.id === Number(params.verificationId)),
    );
    if (!v) return problem(404, { code: 'NOT_FOUND' });
    advance(v);
    return HttpResponse.json(toVerification(v));
  }),
  http.patch(api('/verifications/:verificationId'), async ({ params, request }) => {
    await latency();
    const g = requireUser('DEVELOPER', 'TECH_LEAD', 'DBA');
    if (g.error) return g.error;
    const v = ofOpenProject(
      g.user,
      db.verifications.find((x) => x.id === Number(params.verificationId)),
    );
    if (!v) return problem(404, { code: 'NOT_FOUND' });
    const own = v.requestedBy === g.user.displayName;
    if (!own && !g.user.roles.includes('TECH_LEAD')) return problem(403, { code: 'FORBIDDEN' });
    const body = (await readJson(request)) as Partial<VerificationPatch> | undefined;
    if (body?.status !== 'CANCELLED' || Object.keys(body).length !== 1)
      return problem(422, {
        code: 'VALIDATION_FAILED',
        fieldErrors: [{ field: 'status', code: body?.status === undefined ? 'REQUIRED' : 'FORMAT' }],
      });
    // Only a job that has not started can be cancelled (ADR 0021).
    if (v.status !== 'QUEUED') return problem(409, { code: 'VERIFICATION_NOT_CANCELLABLE' });
    Object.assign(v, {
      status: 'CANCELLED',
      finishedAt: new Date().toISOString(),
      step: null,
      run: null,
      secondsLeft: null,
      queuePosition: null,
    });
    return HttpResponse.json(toVerification(v));
  }),
  http.get(api('/verifications/:verificationId/result'), async ({ params }) => {
    await latency();
    const g = requireUser();
    if (g.error) return g.error;
    const v = ofOpenProject(
      g.user,
      db.verifications.find((x) => x.id === Number(params.verificationId)),
    );
    const n = v ? resultNumbers[v.id] : undefined;
    const suggestion = v ? toSuggestion(v.suggestionId) : undefined;
    if (!v || v.status !== 'DONE' || !n || !suggestion || !v.verdict)
      return problem(404, { code: 'NOT_FOUND' });
    const measurements = measurementsFor(v.id, v.repetitions);
    const times = (variant: 'BEFORE' | 'AFTER') =>
      measurements.filter((m) => m.variant === variant).map((m) => m.durationMs);
    const result: VerificationResult = {
      verification: toVerification(v),
      suggestion,
      workload: v.workload,
      saving:
        v.verdict === 'IMPROVES' && suggestion.kind === 'CREATE_INDEX'
          ? {
              endpoint: 'GET /owners',
              unit: 'REQUEST',
              savedMs: n.before - n.after,
              databaseMs: n.before * 1.2,
            }
          : null,
      snapshotName:
        (db.snapshots[v.projectId] ?? [])
          .find((x) => x.id === v.snapshotId)
          ?.fileName.replace(/\.dump$/, '') ?? 'database copy',
      verdict: v.verdict,
      ratio: n.ratio,
      ciLower: n.ciLower,
      ciUpper: n.ciUpper,
      neutralLower: 0.95,
      neutralUpper: 1.05,
      baselineCv: n.baselineCv,
      cvLimit: 0.1,
      before: { medianMs: n.before, p95Ms: percentile(times('BEFORE'), 0.95), queriesPerRequest: n.qBefore },
      after: { medianMs: n.after, p95Ms: percentile(times('AFTER'), 0.95), queriesPerRequest: n.qAfter },
      measurements,
      // Deprecated since contract 0.8.0 (ADR 0043); the server still sends them, so the mock does too.
      // eslint-disable-next-line @typescript-eslint/no-deprecated
      planBefore: n.plans[0]?.before ?? null,
      // eslint-disable-next-line @typescript-eslint/no-deprecated
      planAfter: n.plans[0]?.after ?? null,
      plans: n.plans,
      queries: queriesOf(v.id),
      conditions: conditions(v.id),
    };
    return HttpResponse.json(result);
  }),

  // ---- database copies ----
  http.get(api('/projects/:projectId/snapshots'), async ({ params }) => {
    await latency();
    const g = requireUser();
    if (g.error) return g.error;
    if (!openProject(g.user, params.projectId)) return problem(404, { code: 'NOT_FOUND' });
    const items = db.snapshots[Number(params.projectId)] ?? [];
    // Files not added yet; the API tells how to add a copy only to a user who may add one.
    const files = g.user.roles.some((r) => r === 'DBA' || r === 'ADMINISTRATOR')
      ? serverFolderFiles.filter((f) => !items.some((s) => s.fileName === f.fileName))
      : undefined;
    return HttpResponse.json({
      items,
      folderConfigured: true,
      files: files?.map((f) => f.fileName) ?? [],
      ...(files && {
        folder: { path: '/srv/qopt/snapshots', files },
        upload: { maxBytes: MAX_UPLOAD_BYTES, partBytes: PART_BYTES },
      }),
    });
  }),
  http.post(api('/projects/:projectId/snapshots'), async ({ params, request }) => {
    await latency();
    const g = requireUser('DBA', 'ADMINISTRATOR');
    if (g.error) return g.error;
    const projectId = Number(params.projectId);
    if (!openProject(g.user, projectId)) return problem(404, { code: 'NOT_FOUND' });
    const fileName = ((await request.json()) as { fileName?: string }).fileName?.trim() ?? '';
    const list = db.snapshots[projectId] ?? [];
    if (!fileName)
      return problem(422, {
        code: 'VALIDATION_FAILED',
        fieldErrors: [{ field: 'fileName', code: 'REQUIRED' }],
      });
    if (list.some((s) => s.fileName === fileName)) return problem(409, { code: 'SNAPSHOT_EXISTS' });
    if (!fileName.endsWith('.dump')) return problem(422, { code: 'SNAPSHOT_FORMAT' });
    if (fileName.startsWith('missing')) return problem(422, { code: 'SNAPSHOT_NOT_IN_FOLDER' });
    const snapshot = {
      id: nextId(),
      fileName,
      serverVersion: '18.0',
      sizeBytes: 412_000_000,
      registeredAt: new Date().toISOString(),
      registeredBy: g.user.displayName,
      uploaded: false,
    };
    addSnapshot(projectId, snapshot);
    return HttpResponse.json(snapshot, { status: 201 });
  }),
  http.delete(api('/projects/:projectId/snapshots/:snapshotId'), async ({ params }) => {
    await latency();
    const g = requireUser('DBA', 'ADMINISTRATOR');
    if (g.error) return g.error;
    const projectId = Number(params.projectId);
    const project = openProject(g.user, projectId);
    const list = db.snapshots[projectId] ?? [];
    if (!project || !list.some((s) => s.id === Number(params.snapshotId)))
      return problem(404, { code: 'NOT_FOUND' });
    db.snapshots[projectId] = list.filter((s) => s.id !== Number(params.snapshotId));
    project.hasSnapshot = db.snapshots[projectId].length > 0;
    return new HttpResponse(null, { status: 204 });
  }),
  http.post(api('/projects/:projectId/snapshot-uploads'), async ({ params, request }) => {
    await latency();
    const g = requireUser('DBA', 'ADMINISTRATOR');
    if (g.error) return g.error;
    const projectId = Number(params.projectId);
    if (!openProject(g.user, projectId)) return problem(404, { code: 'NOT_FOUND' });
    const { fileName, sizeBytes } = (await request.json()) as Pick<SnapshotUpload, 'fileName' | 'sizeBytes'>;
    if (sizeBytes > MAX_UPLOAD_BYTES)
      return problem(422, { code: 'SNAPSHOT_TOO_LARGE', maxBytes: MAX_UPLOAD_BYTES });
    const same = db.uploads.find(
      (u) => u.projectId === projectId && u.fileName === fileName && u.sizeBytes === sizeBytes,
    );
    const upload = same ?? {
      id: crypto.randomUUID(),
      projectId,
      fileName,
      sizeBytes,
      offset: 0,
      partBytes: PART_BYTES,
    };
    if (!same) db.uploads.push(upload);
    return HttpResponse.json(uploadBody(upload));
  }),
  http.put(api('/projects/:projectId/snapshot-uploads/:uploadId'), async ({ params, request }) => {
    await latency();
    const g = requireUser('DBA', 'ADMINISTRATOR');
    if (g.error) return g.error;
    const upload = db.uploads.find((u) => u.id === params.uploadId);
    if (!upload) return problem(404, { code: 'NOT_FOUND' });
    if (Number(new URL(request.url).searchParams.get('offset')) !== upload.offset)
      return problem(409, { code: 'SNAPSHOT_UPLOAD_OFFSET', offset: upload.offset });
    const part = await request.arrayBuffer();
    if (upload.offset === 0 && new TextDecoder().decode(part.slice(0, 5)) !== 'PGDMP') {
      db.uploads = db.uploads.filter((u) => u !== upload);
      return problem(422, { code: 'SNAPSHOT_FORMAT' });
    }
    upload.offset += part.byteLength;
    return HttpResponse.json(uploadBody(upload));
  }),
  http.post(api('/projects/:projectId/snapshot-uploads/:uploadId/complete'), async ({ params }) => {
    await latency();
    const g = requireUser('DBA', 'ADMINISTRATOR');
    if (g.error) return g.error;
    const projectId = Number(params.projectId);
    const upload = db.uploads.find((u) => u.id === params.uploadId);
    if (!upload) return problem(404, { code: 'NOT_FOUND' });
    if (upload.offset !== upload.sizeBytes)
      return problem(409, { code: 'SNAPSHOT_UPLOAD_OFFSET', offset: upload.offset });
    db.uploads = db.uploads.filter((u) => u !== upload);
    const snapshot = {
      id: nextId(),
      fileName: upload.fileName,
      serverVersion: '18.0',
      sizeBytes: upload.sizeBytes,
      registeredAt: new Date().toISOString(),
      registeredBy: g.user.displayName,
      uploaded: true,
    };
    addSnapshot(projectId, snapshot);
    return HttpResponse.json(snapshot, { status: 201 });
  }),
  http.delete(api('/projects/:projectId/snapshot-uploads/:uploadId'), async ({ params }) => {
    await latency();
    const g = requireUser('DBA', 'ADMINISTRATOR');
    if (g.error) return g.error;
    if (!db.uploads.some((u) => u.id === params.uploadId)) return problem(404, { code: 'NOT_FOUND' });
    db.uploads = db.uploads.filter((u) => u.id !== params.uploadId);
    return new HttpResponse(null, { status: 204 });
  }),

  // ---- users ----
  http.get(api('/users'), async ({ request }) => {
    await latency();
    const g = requireUser('ADMINISTRATOR');
    if (g.error) return g.error;
    const paged = paginate(
      request,
      db.users.map((u) => toUser(u, g.user)),
    );
    if (paged.error) return paged.error;
    return HttpResponse.json({ items: paged.items, page: paged.page });
  }),
  http.post(api('/users'), async ({ request }) => {
    await latency();
    const g = requireUser('ADMINISTRATOR');
    if (g.error) return g.error;
    const body = (await request.json()) as AddUserRequest;
    if (db.users.some((u) => u.email.toLowerCase() === body.email.trim().toLowerCase()))
      return problem(409, { code: 'EMAIL_TAKEN' });
    if (!body.roles.length || body.temporaryPassword.length < 7 || !body.fullName.trim())
      return problem(422, { code: 'VALIDATION_FAILED' });
    const user: MockUser = {
      id: nextId(),
      fullName: body.fullName.trim(),
      displayName: maskName(body.fullName),
      email: body.email.trim(),
      roles: body.roles,
      active: true,
      lastSignInAt: null,
    };
    db.users.push(user);
    return HttpResponse.json(toUser(user, g.user), { status: 201 });
  }),
  http.patch(api('/users/:userId'), async ({ params, request }) => {
    await latency();
    const g = requireUser('ADMINISTRATOR');
    if (g.error) return g.error;
    const user = db.users.find((u) => u.id === Number(params.userId));
    if (!user) return problem(404, { code: 'NOT_FOUND' });
    const body = (await readJson(request)) as Partial<UserPatch> | undefined;
    if (body?.active !== false || Object.keys(body).length !== 1)
      return problem(422, {
        code: 'VALIDATION_FAILED',
        fieldErrors: [{ field: 'active', code: body?.active === undefined ? 'REQUIRED' : 'FORMAT' }],
      });
    if (user.id === g.user.id) return problem(409, { code: 'OWN_ACCOUNT' });
    user.active = false;
    return HttpResponse.json(toUser(user, g.user));
  }),
  http.put(api('/users/:userId/roles'), async ({ params, request }) => {
    await latency();
    const g = requireUser('ADMINISTRATOR');
    if (g.error) return g.error;
    const user = db.users.find((u) => u.id === Number(params.userId));
    if (!user) return problem(404, { code: 'NOT_FOUND' });
    const body = (await readJson(request)) as Partial<UserRolesRequest> | undefined;
    if (!body?.roles?.length)
      return problem(422, {
        code: 'VALIDATION_FAILED',
        fieldErrors: [{ field: 'roles', code: 'REQUIRED' }],
      });
    if (user.id === g.user.id && !body.roles.includes('ADMINISTRATOR'))
      return problem(409, { code: 'OWN_ACCOUNT' });
    user.roles = [...new Set(body.roles)];
    return HttpResponse.json(toUser(user, g.user));
  }),
  // Query tuning assistant (ADR 0046). The static demo has no server and no language model, so it answers like a
  // server with the assistant off (404) or unable to answer (503) and never invents an answer. The SPA shows "assistant
  // unavailable in the static demo" in mock mode without calling these.
  http.get(api('/assistant'), () => {
    const g = requireUser();
    if (g.error) return g.error;
    return problem(404, { code: 'NOT_FOUND' });
  }),
  http.post(api('/projects/:projectId/assistant/conversations'), () => {
    const g = requireUser();
    if (g.error) return g.error;
    return problem(503, { code: 'ASSISTANT_UNAVAILABLE', detail: DEMO_ASSISTANT });
  }),
  http.get(api('/assistant/conversations/:conversationId'), () => {
    const g = requireUser();
    if (g.error) return g.error;
    return problem(404, { code: 'NOT_FOUND' });
  }),
  http.post(api('/assistant/conversations/:conversationId/messages'), () => {
    const g = requireUser();
    if (g.error) return g.error;
    return problem(503, { code: 'ASSISTANT_UNAVAILABLE', detail: DEMO_ASSISTANT });
  }),
  http.put(api('/assistant/conversations/:conversationId/messages/:messageId/feedback'), () => {
    const g = requireUser();
    if (g.error) return g.error;
    return problem(404, { code: 'NOT_FOUND' });
  }),
  // Models of the assistant (ADR 0054). The static demo has no server to keep an encrypted key nor a model to call:
  // the settings show the assistant off, saving answers like a server without an encryption secret (503) and a
  // test reports that the model did not answer.
  http.get(api('/assistant/settings'), () => {
    const g = requireUser('ADMINISTRATOR');
    if (g.error) return g.error;
    return HttpResponse.json(demoAssistantSettings());
  }),
  http.put(api('/assistant/settings/:slotId'), async ({ request }) => {
    const g = requireUser('ADMINISTRATOR');
    if (g.error) return g.error;
    const body = (await request.json()) as Partial<AssistantModelRequest>;
    if (!body.model?.trim())
      return problem(422, { code: 'VALIDATION_FAILED', fieldErrors: [{ field: 'model', code: 'REQUIRED' }] });
    return problem(503, { code: 'ASSISTANT_UNAVAILABLE', detail: DEMO_ASSISTANT });
  }),
  http.delete(api('/assistant/settings/:slotId'), () => {
    const g = requireUser('ADMINISTRATOR');
    if (g.error) return g.error;
    return HttpResponse.json(demoAssistantSettings());
  }),
  http.post(api('/assistant/settings/:slotId/test'), async ({ request }) => {
    const g = requireUser('ADMINISTRATOR');
    if (g.error) return g.error;
    const body = (await request.json()) as Partial<AssistantModelRequest>;
    if (!body.model?.trim())
      return problem(422, { code: 'VALIDATION_FAILED', fieldErrors: [{ field: 'model', code: 'REQUIRED' }] });
    await latency();
    return HttpResponse.json({
      ok: false,
      model: null,
      latencyMs: 0,
      error: 'SERVER',
      detail: DEMO_ASSISTANT,
    });
  }),
  http.get(api('/roles'), () => {
    const g = requireUser();
    if (g.error) return g.error;
    return HttpResponse.json([
      { code: 'DEVELOPER', name: 'Developer', description: 'Views problems and starts verifications.' },
      { code: 'TECH_LEAD', name: 'Tech lead', description: 'Accepts or rejects tested suggestions.' },
      { code: 'DBA', name: 'DBA', description: 'Adds database copies and starts verifications.' },
      {
        code: 'ADMINISTRATOR',
        name: 'Administrator',
        description: 'Registers projects, creates access keys and manages users.',
      },
    ]);
  }),
];

/**
 * Live telemetry of a mock project. The demo receives no batches, so the windows are empty; the totals are the
 * project's figures, one batch per 63 statements (any split will do).
 */
function liveIngestOf(p: (typeof db.projects)[number]): LiveIngest {
  const window = (seconds: number) => ({ seconds, batches: 0, statements: 0, statementsPerSecond: 0 });
  return {
    projectId: p.id,
    generatedAt: new Date().toISOString(),
    totalStatements: p.queries,
    totalBatches: Math.ceil(p.queries / 63),
    endpoints: p.endpoints,
    lastReceivedAt: connectionOf(p).lastDataAt ?? null,
    lastBatchId: null,
    lastMinute: window(60),
    lastFiveMinutes: window(300),
    slowestEndpoints: [],
    requestsPerSecond: p.streaming ? 3.2 : 0,
  };
}
