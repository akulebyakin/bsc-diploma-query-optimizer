/**
 * Contract test of the mock API (issue #120, SPA half): every answer of src/mocks/handlers.ts is checked against
 * docs/api/openapi.yaml. A status the contract does not document, a body that does not match the response schema, a
 * wrong content type, an operation without a mock handler or a handler without an operation fails the test.
 */
import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import Ajv2020, { type ValidateFunction } from 'ajv/dist/2020';
import addFormats from 'ajv-formats';
import { parse } from 'yaml';
import { describe, expect, it } from 'vitest';
import { db } from './db';
import { handlers } from './handlers';

type Method = 'get' | 'post' | 'put' | 'patch' | 'delete';
interface MediaType {
  schema?: unknown;
}
interface Response {
  $ref?: string;
  content?: Record<string, MediaType>;
}
interface Operation {
  operationId: string;
  /** Missing = the global requirement (session cookie or bearer token); [] = open to guests. */
  security?: unknown[];
  responses: Record<string, Response>;
}
interface Contract {
  paths: Record<string, Partial<Record<Method, Operation>>>;
  components: { responses: Record<string, Response>; schemas: Record<string, unknown> };
}

// Tests run from qopt-web/ (npm scripts, the Vitest root); the contract is next to it in docs/api/.
const contract = parse(readFileSync(resolve(process.cwd(), '../docs/api/openapi.yaml'), 'utf8')) as Contract;

// OpenAPI 3.1 schemas are JSON Schema 2020-12. Formats the contract uses for numbers are documentation only.
const ajv = new Ajv2020({ allErrors: true, strict: false });
addFormats(ajv);
['int32', 'int64', 'float', 'double'].forEach((f) => ajv.addFormat(f, true));
ajv.addSchema({ $id: 'openapi.json', components: { schemas: contract.components.schemas } });

/** Makes the local references of a response schema point into the registered contract document. */
function rebase(node: unknown): unknown {
  if (Array.isArray(node)) return node.map(rebase);
  if (node && typeof node === 'object') {
    return Object.fromEntries(
      Object.entries(node).map(([k, v]) => [
        k,
        k === '$ref' && typeof v === 'string' && v.startsWith('#/') ? `openapi.json${v}` : rebase(v),
      ]),
    );
  }
  return node;
}

function resolveResponse(response: Response): Response {
  if (!response.$ref) return response;
  const name = response.$ref.replace('#/components/responses/', '');
  const target = contract.components.responses[name];
  if (!target) throw new Error(`Unknown response ${response.$ref}`);
  return target;
}

const validators = new Map<string, ValidateFunction>();
function validatorFor(key: string, schema: unknown): ValidateFunction {
  let fn = validators.get(key);
  if (!fn) {
    fn = ajv.compile(rebase(schema) as object);
    validators.set(key, fn);
  }
  return fn;
}

const operations = Object.entries(contract.paths).flatMap(([path, item]) =>
  (['get', 'post', 'put', 'patch', 'delete'] as const)
    .filter((m) => item[m])
    .map((method) => ({ method, path, op: item[method]! })),
);
const byId = new Map(operations.map((o) => [o.op.operationId, o]));

/** "/projects/{projectId}" -> "/projects/:projectId" (the path syntax of MSW). */
const toMsw = (path: string) => path.replace(/\{(\w+)\}/g, ':$1');
const handlerRoutes = handlers.map((h) => {
  const info = h.info as { method: string; path: string };
  return { method: info.method.toLowerCase(), path: info.path.replace('*/api/v1', '') };
});

interface Case {
  operationId: string;
  /** Concrete path under /api/v1. */
  path: string;
  as?: 'developer' | 'tech.lead' | 'dba' | 'admin' | null;
  /** An object goes as JSON, a string as the bytes of a file. */
  body?: unknown;
  status: number;
  /** Requests to send first (e.g. polls), whose answers are validated too; same operation unless named. */
  before?: (Omit<Case, 'operationId' | 'before'> & { operationId?: string })[];
}

const users = { developer: 1, 'tech.lead': 2, dba: 3, admin: 4 } as const;

const cases: Case[] = [
  // session
  { operationId: 'getSession', path: '/session', as: null, status: 204 },
  { operationId: 'getSession', path: '/session', as: 'developer', status: 200 },
  { operationId: 'listProblemTypes', path: '/problem-types', as: null, status: 200 },
  { operationId: 'getProfile', path: '/profile', as: 'developer', status: 200 },
  { operationId: 'getProfile', path: '/profile', as: null, status: 401 },
  {
    operationId: 'updateProfile',
    path: '/profile',
    as: 'developer',
    body: { fullName: 'Denis Dvorak' },
    status: 200,
  },
  { operationId: 'updateProfile', path: '/profile', as: 'developer', body: { fullName: ' ' }, status: 422 },
  {
    operationId: 'createAgentKey',
    path: '/profile/agent-keys',
    as: 'developer',
    body: { name: 'Claude Code', projectId: 1, scope: 'VERIFY' },
    status: 201,
  },
  {
    operationId: 'createAgentKey',
    path: '/profile/agent-keys',
    as: 'developer',
    body: { name: 'Claude Code', projectId: 99, scope: 'READ' },
    status: 422,
  },
  { operationId: 'listAgentKeys', path: '/profile/agent-keys', as: 'developer', status: 200 },
  {
    operationId: 'revokeAgentKey',
    path: '/profile/agent-keys/1001',
    as: 'developer',
    status: 200,
    before: [
      {
        operationId: 'createAgentKey',
        path: '/profile/agent-keys',
        as: 'developer',
        body: { name: 'Cursor', projectId: 1, scope: 'READ' },
        status: 201,
      },
    ],
  },
  { operationId: 'revokeAgentKey', path: '/profile/agent-keys/999', as: 'developer', status: 404 },
  // projects
  { operationId: 'listProjects', path: '/projects', as: 'developer', status: 200 },
  { operationId: 'listProjects', path: '/projects', as: null, status: 401 },
  {
    operationId: 'registerProject',
    path: '/projects',
    as: 'admin',
    body: { name: 'Owners Service' },
    status: 201,
  },
  {
    operationId: 'registerProject',
    path: '/projects',
    as: 'developer',
    body: { name: 'Orders Service' },
    status: 201,
  },
  {
    operationId: 'registerProject',
    path: '/projects',
    as: 'admin',
    body: { name: 'SPRING PETCLINIC' },
    status: 409,
  },
  { operationId: 'registerProject', path: '/projects', as: 'admin', body: { name: ' ' }, status: 422 },
  { operationId: 'getProject', path: '/projects/1', as: 'developer', status: 200 },
  { operationId: 'getProject', path: '/projects/99', as: 'developer', status: 404 },
  { operationId: 'getConnection', path: '/projects/1/connection', as: 'developer', status: 200 },
  { operationId: 'getConnection', path: '/projects/3/connection', as: 'developer', status: 200 },
  { operationId: 'createAccessKey', path: '/projects/1/access-key', as: 'admin', status: 201 },
  { operationId: 'listMembers', path: '/projects/1/members', as: 'developer', status: 200 },
  {
    operationId: 'addMember',
    path: '/projects/1/members',
    as: 'admin',
    body: { email: 'dba@example.org' },
    status: 201,
  },
  {
    operationId: 'addMember',
    path: '/projects/1/members',
    as: 'developer',
    body: { email: 'dba@example.org' },
    status: 403,
  },
  {
    operationId: 'addMember',
    path: '/projects/1/members',
    as: 'admin',
    body: { email: 'nobody@example.org' },
    status: 422,
  },
  { operationId: 'removeMember', path: '/projects/1/members/1', as: 'admin', status: 204 },
  { operationId: 'removeMember', path: '/projects/1/members/4', as: 'admin', status: 404 },
  { operationId: 'removeMember', path: '/projects/1/members/1', as: 'developer', status: 403 },
  { operationId: 'getLiveIngest', path: '/projects/1/live', as: 'developer', status: 200 },
  { operationId: 'getLiveIngest', path: '/projects/99/live', as: 'developer', status: 404 },
  { operationId: 'getEndpointAnalytics', path: '/projects/1/live/analytics', as: 'developer', status: 200 },
  {
    operationId: 'getEndpointAnalytics',
    path: '/projects/2/live/analytics?period=24h&source=TESTS',
    as: 'developer',
    status: 200,
  },
  { operationId: 'getEndpointAnalytics', path: '/projects/99/live/analytics', as: 'developer', status: 404 },
  {
    operationId: 'getQueryStatistics',
    path: '/projects/1/live/query-statistics',
    as: 'developer',
    status: 200,
  },
  {
    operationId: 'getQueryStatistics',
    path: '/projects/2/live/query-statistics?period=24h&origin=KAFKA&sort=SLOWEST',
    as: 'developer',
    status: 200,
  },
  {
    operationId: 'getQueryStatistics',
    path: '/projects/1/live/query-statistics?sort=x',
    as: 'developer',
    status: 422,
  },
  {
    operationId: 'getQueryStatistics',
    path: '/projects/99/live/query-statistics',
    as: 'developer',
    status: 404,
  },
  {
    operationId: 'getRunQueries',
    path: '/projects/1/live/queries?endpoint=GET%20/owners/%7BownerId%7D',
    as: 'developer',
    status: 200,
  },
  { operationId: 'getRunQueries', path: '/projects/1/live/queries?endpoint=x', as: 'developer', status: 200 },
  { operationId: 'getRunQueries', path: '/projects/1/live/queries', as: 'developer', status: 422 },
  {
    operationId: 'getRunQueries',
    path: '/projects/99/live/queries?endpoint=x',
    as: 'developer',
    status: 404,
  },
  { operationId: 'listVersions', path: '/projects/1/versions', as: 'developer', status: 200 },
  { operationId: 'listVersions', path: '/projects/99/versions', as: 'developer', status: 404 },
  {
    operationId: 'compareVersions',
    path: '/projects/1/version-comparison?before=1.4.0&after=1.5.0&source=TESTS',
    as: 'developer',
    status: 200,
  },
  {
    operationId: 'compareVersions',
    path: '/projects/1/version-comparison?before=1.4.0&after=9.9.9',
    as: 'developer',
    status: 200,
  },
  {
    operationId: 'compareVersions',
    path: '/projects/1/version-comparison?before=1.4.0',
    as: 'developer',
    status: 422,
  },
  {
    operationId: 'compareVersions',
    path: '/projects/99/version-comparison?before=1.4.0&after=1.5.0',
    as: 'developer',
    status: 404,
  },
  { operationId: 'listVersionTests', path: '/projects/1/version-tests', as: 'developer', status: 200 },
  { operationId: 'listVersionTests', path: '/projects/99/version-tests', as: 'developer', status: 404 },
  {
    operationId: 'getVersionTests',
    path: '/projects/1/version-tests/result?before=1.4.0&after=1.5.0',
    as: 'developer',
    status: 200,
  },
  {
    operationId: 'getVersionTests',
    path: '/projects/1/version-tests/result?before=1.4.0',
    as: 'developer',
    status: 422,
  },
  {
    operationId: 'getVersionTests',
    path: '/projects/99/version-tests/result?before=1.4.0&after=1.5.0',
    as: 'developer',
    status: 404,
  },
  { operationId: 'streamLiveIngest', path: '/projects/1/live/stream', as: 'developer', status: 200 },
  { operationId: 'streamLiveIngest', path: '/projects/99/live/stream', as: 'developer', status: 404 },
  { operationId: 'createAccessKey', path: '/projects/1/access-key', as: 'tech.lead', status: 403 },
  { operationId: 'listEndpoints', path: '/projects/1/endpoints', as: 'developer', status: 200 },
  // analyses (experiment scripts)
  { operationId: 'getLatestAnalysis', path: '/projects/1/analyses/latest', as: 'admin', status: 404 },
  { operationId: 'startAnalysis', path: '/projects/1/analyses', as: 'developer', status: 403 },
  { operationId: 'startAnalysis', path: '/projects/99/analyses', as: 'admin', status: 404 },
  { operationId: 'getLatestAnalysis', path: '/projects/99/analyses/latest', as: 'admin', status: 404 },
  {
    operationId: 'getLatestAnalysis',
    path: '/projects/1/analyses/latest',
    as: 'developer',
    status: 200,
    before: [{ operationId: 'startAnalysis', path: '/projects/1/analyses', as: 'admin', status: 202 }],
  },
  {
    operationId: 'getLatestAnalysis',
    path: '/projects/2/analyses/latest',
    as: 'admin',
    status: 200,
    before: [{ operationId: 'startAnalysis', path: '/projects/2/analyses', as: 'admin', status: 202 }],
  },
  // problems
  { operationId: 'listProblems', path: '/projects/1/problems?period=7d', as: 'developer', status: 200 },
  { operationId: 'listProblems', path: '/projects/99/problems', as: 'developer', status: 404 },
  { operationId: 'listProblems', path: '/projects/1/problems?page=1&size=2', as: 'developer', status: 200 },
  { operationId: 'listProblems', path: '/projects/1/problems?size=201', as: 'developer', status: 422 },
  { operationId: 'getProblem', path: '/problems/101', as: 'developer', status: 200 },
  { operationId: 'getProblem', path: '/problems/102', as: 'developer', status: 200 },
  { operationId: 'getProblem', path: '/problems/999', as: 'developer', status: 404 },
  { operationId: 'getCodePlace', path: '/problems/101/code-place', as: 'developer', status: 200 },
  { operationId: 'getCodePlace', path: '/problems/999/code-place', as: 'developer', status: 404 },
  {
    operationId: 'markWontFix',
    path: '/problems/101/wont-fix',
    as: 'tech.lead',
    body: { reason: 'The table is small and does not grow.' },
    status: 200,
  },
  {
    operationId: 'markWontFix',
    path: '/problems/101/wont-fix',
    as: 'developer',
    body: { reason: 'The table is small and does not grow.' },
    status: 403,
  },
  {
    operationId: 'markWontFix',
    path: '/problems/101/wont-fix',
    as: 'tech.lead',
    body: { reason: 'short' },
    status: 422,
  },
  {
    operationId: 'markWontFix',
    path: '/problems/999/wont-fix',
    as: 'tech.lead',
    body: { reason: 'The table is small and does not grow.' },
    status: 404,
  },
  { operationId: 'clearWontFix', path: '/problems/109/wont-fix', as: 'tech.lead', status: 200 },
  { operationId: 'clearWontFix', path: '/problems/109/wont-fix', as: 'developer', status: 403 },
  // suggestions
  { operationId: 'listSuggestions', path: '/projects/1/suggestions', as: 'developer', status: 200 },
  {
    operationId: 'listSuggestions',
    path: '/projects/1/suggestions?page=0&size=1',
    as: 'developer',
    status: 200,
  },
  { operationId: 'getSuggestion', path: '/suggestions/201', as: 'developer', status: 200 },
  { operationId: 'getSuggestion', path: '/suggestions/999', as: 'developer', status: 404 },
  {
    operationId: 'decide',
    path: '/suggestions/201/decision',
    as: 'tech.lead',
    body: { decision: 'ACCEPT', expectedStatus: 'VERIFIED' },
    status: 200,
  },
  {
    operationId: 'decide',
    path: '/suggestions/201/decision',
    as: 'developer',
    body: { decision: 'ACCEPT', expectedStatus: 'VERIFIED' },
    status: 403,
  },
  {
    operationId: 'decide',
    path: '/suggestions/201/decision',
    as: 'tech.lead',
    body: { decision: 'ACCEPT', expectedStatus: 'UNVERIFIED' },
    status: 409,
  },
  {
    operationId: 'decide',
    path: '/suggestions/201/decision',
    as: 'tech.lead',
    body: { decision: 'REJECT', reason: 'short', expectedStatus: 'VERIFIED' },
    status: 422,
  },
  // fix plan
  { operationId: 'getFixPlan', path: '/projects/1/fix-plan', as: 'developer', status: 200 },
  { operationId: 'getFixPlan', path: '/projects/99/fix-plan', as: 'developer', status: 404 },
  {
    operationId: 'addPlannedFix',
    path: '/projects/1/fix-plan/fixes',
    as: 'developer',
    body: { suggestionId: 204 },
    status: 200,
  },
  {
    operationId: 'addPlannedFix',
    path: '/projects/1/fix-plan/fixes',
    as: 'developer',
    body: { suggestionId: 999 },
    status: 404,
  },
  {
    operationId: 'addPlannedFix',
    path: '/projects/1/fix-plan/fixes',
    as: 'admin',
    body: { suggestionId: 204 },
    status: 403,
  },
  {
    operationId: 'addPlannedFix',
    path: '/projects/1/fix-plan/fixes',
    as: 'developer',
    body: {},
    status: 422,
  },
  {
    operationId: 'addPlannedFix',
    path: '/projects/1/fix-plan/fixes',
    as: 'developer',
    body: { problemId: 101 },
    status: 200,
  },
  { operationId: 'removePlannedFix', path: '/projects/1/fix-plan/fixes/1', as: 'developer', status: 200 },
  {
    operationId: 'markCodeChanged',
    path: '/projects/1/fix-plan/code-changed',
    as: 'developer',
    body: { fixIds: [1] },
    before: [
      {
        operationId: 'addPlannedFix',
        path: '/projects/1/fix-plan/fixes',
        as: 'developer',
        body: { suggestionId: 204 },
        status: 200,
      },
    ],
    status: 200,
  },
  {
    operationId: 'markCodeChanged',
    path: '/projects/1/fix-plan/code-changed',
    as: 'developer',
    body: { fixIds: [999] },
    status: 422,
  },
  {
    operationId: 'undoCodeChanged',
    path: '/projects/1/fix-plan/fixes/1/code-changed',
    as: 'developer',
    before: [
      {
        operationId: 'addPlannedFix',
        path: '/projects/1/fix-plan/fixes',
        as: 'developer',
        body: { suggestionId: 204 },
        status: 200,
      },
      {
        operationId: 'markCodeChanged',
        path: '/projects/1/fix-plan/code-changed',
        as: 'developer',
        body: { fixIds: [1] },
        status: 200,
      },
    ],
    status: 200,
  },
  {
    operationId: 'setApplicationUrl',
    path: '/projects/1/fix-plan/application-url',
    as: 'developer',
    body: { applicationUrl: 'http://localhost:8080' },
    status: 200,
  },
  {
    operationId: 'createPullRequest',
    path: '/projects/1/fix-plan/pull-request',
    as: 'developer',
    body: { fixIds: [1] },
    before: [
      {
        operationId: 'connectRepository',
        path: '/projects/1/repository',
        as: 'admin',
        body: { repository: 'example/petclinic', token: 'github_pat_1' },
        status: 200,
      },
      {
        operationId: 'addPlannedFix',
        path: '/projects/1/fix-plan/fixes',
        as: 'developer',
        body: { suggestionId: 204 },
        status: 200,
      },
    ],
    status: 200,
  },
  {
    operationId: 'createPullRequest',
    path: '/projects/1/fix-plan/pull-request',
    as: 'developer',
    body: { fixIds: [1] },
    status: 422,
  },
  // repository
  { operationId: 'getRepository', path: '/projects/1/repository', as: 'developer', status: 200 },
  { operationId: 'getRepository', path: '/projects/99/repository', as: 'developer', status: 404 },
  {
    operationId: 'connectRepository',
    path: '/projects/1/repository',
    as: 'admin',
    body: { repository: 'example/petclinic', token: 'github_pat_1' },
    status: 200,
  },
  {
    operationId: 'connectRepository',
    path: '/projects/1/repository',
    as: 'admin',
    body: { repository: 'example/petclinic' },
    status: 422,
  },
  {
    operationId: 'connectRepository',
    path: '/projects/1/repository',
    as: 'developer',
    body: { repository: 'example/petclinic', token: 'github_pat_1' },
    status: 403,
  },
  { operationId: 'registerGitHubApp', path: '/projects/1/repository/github-app', as: 'admin', status: 200 },
  {
    operationId: 'registerGitHubApp',
    path: '/projects/1/repository/github-app',
    as: 'developer',
    status: 403,
  },
  { operationId: 'signInToGitHub', path: '/projects/1/repository/github-sign-in', as: 'admin', status: 200 },
  { operationId: 'listRepositoryChoices', path: '/projects/1/repository/choices', as: 'admin', status: 200 },
  {
    operationId: 'addWorkflow',
    path: '/projects/1/repository/workflow',
    as: 'admin',
    body: { runnerLabels: ['self-hosted'] },
    before: [
      {
        operationId: 'connectRepository',
        path: '/projects/1/repository',
        as: 'admin',
        body: { repository: 'example/petclinic', token: 'github_pat_1' },
        status: 200,
      },
    ],
    status: 200,
  },
  {
    operationId: 'addWorkflow',
    path: '/projects/1/repository/workflow',
    as: 'admin',
    body: { runnerLabels: ['self-hosted'] },
    status: 422,
  },
  { operationId: 'disconnectRepository', path: '/projects/1/repository', as: 'admin', status: 204 },
  // verifications
  {
    operationId: 'getVerificationOptions',
    path: '/suggestions/206/verification-options',
    as: 'developer',
    status: 200,
  },
  {
    operationId: 'startVerification',
    path: '/suggestions/206/verifications',
    as: 'developer',
    body: { snapshotId: 1, workloadId: 'GET /owners/{ownerId}|24h', repetitions: 10 },
    status: 201,
  },
  { operationId: 'listScenarios', path: '/suggestions/206/scenarios', as: 'developer', status: 200 },
  { operationId: 'listScenarios', path: '/suggestions/201/scenarios', as: 'developer', status: 200 },
  { operationId: 'listScenarios', path: '/suggestions/9999/scenarios', as: 'developer', status: 404 },
  {
    operationId: 'createScenario',
    path: '/suggestions/206/scenarios',
    as: 'developer',
    body: { name: 'more runs', document: { schemaVersion: 1, change: { kind: 'CREATE_INDEX' } } },
    status: 201,
  },
  {
    operationId: 'createScenario',
    path: '/suggestions/206/scenarios',
    as: 'developer',
    body: { document: { schemaVersion: 2 } },
    status: 422,
  },
  {
    operationId: 'createScenario',
    path: '/suggestions/206/scenarios',
    as: 'admin',
    body: { document: { schemaVersion: 1 } },
    status: 403,
  },
  {
    operationId: 'startVerification',
    path: '/suggestions/206/verifications',
    as: 'admin',
    body: { snapshotId: 1, workloadId: 'GET /owners/{ownerId}|24h', repetitions: 10 },
    status: 403,
  },
  {
    operationId: 'startVerification',
    path: '/suggestions/208/verifications',
    as: 'developer',
    body: { snapshotId: 1, workloadId: 'GET /visits|24h', repetitions: 10 },
    status: 422,
  },
  {
    operationId: 'startVerification',
    path: '/suggestions/206/verifications',
    as: 'developer',
    body: { snapshotId: 1, workloadId: 'x|1h', repetitions: 10 },
    status: 422,
  },
  {
    operationId: 'startVerification',
    path: '/suggestions/206/verifications',
    as: 'developer',
    body: { snapshotId: 1, workloadId: 'x|24h', repetitions: 10 },
    status: 409,
    before: [
      {
        operationId: 'startVerification',
        path: '/suggestions/206/verifications',
        as: 'developer',
        body: { snapshotId: 1, workloadId: 'x|24h', repetitions: 10 },
        status: 201,
      },
    ],
  },
  { operationId: 'listVerifications', path: '/projects/1/verifications', as: 'developer', status: 200 },
  {
    operationId: 'listVerifications',
    path: '/projects/1/verifications?page=-1',
    as: 'developer',
    status: 422,
  },
  { operationId: 'getVerification', path: '/verifications/301', as: 'developer', status: 200 },
  { operationId: 'getVerification', path: '/verifications/305', as: 'developer', status: 200 },
  { operationId: 'getVerification', path: '/verifications/999', as: 'developer', status: 404 },
  {
    operationId: 'cancelVerification',
    path: '/verifications/301',
    as: 'tech.lead',
    body: { status: 'CANCELLED' },
    status: 409,
  },
  {
    operationId: 'cancelVerification',
    path: '/verifications/302',
    as: 'developer',
    body: { status: 'CANCELLED' },
    status: 403,
  },
  // The mock database is reset before every case, so the verification started first gets id 1001 (src/mocks/db.ts).
  {
    operationId: 'cancelVerification',
    path: '/verifications/1001',
    as: 'developer',
    body: { status: 'CANCELLED' },
    status: 200,
    before: [
      {
        operationId: 'startVerification',
        path: '/suggestions/206/verifications',
        as: 'developer',
        body: { snapshotId: 1, workloadId: 'x|24h', repetitions: 10 },
        status: 201,
      },
    ],
  },
  {
    operationId: 'cancelVerification',
    path: '/verifications/1001',
    as: 'developer',
    body: { status: 'DONE' },
    status: 422,
    before: [
      {
        operationId: 'startVerification',
        path: '/suggestions/206/verifications',
        as: 'developer',
        body: { snapshotId: 1, workloadId: 'x|24h', repetitions: 10 },
        status: 201,
      },
    ],
  },
  { operationId: 'getVerificationResult', path: '/verifications/301/result', as: 'developer', status: 200 },
  { operationId: 'getVerificationResult', path: '/verifications/305/result', as: 'developer', status: 404 },
  // database copies
  { operationId: 'listSnapshots', path: '/projects/1/snapshots', as: 'developer', status: 200 },
  {
    operationId: 'addSnapshot',
    path: '/projects/2/snapshots',
    as: 'dba',
    body: { fileName: 'visits.dump' },
    status: 201,
  },
  {
    operationId: 'addSnapshot',
    path: '/projects/1/snapshots',
    as: 'developer',
    body: { fileName: 'x.dump' },
    status: 403,
  },
  {
    operationId: 'addSnapshot',
    path: '/projects/1/snapshots',
    as: 'dba',
    body: { fileName: 'petclinic-copy.dump' },
    status: 409,
  },
  {
    operationId: 'addSnapshot',
    path: '/projects/1/snapshots',
    as: 'dba',
    body: { fileName: 'copy.sql' },
    status: 422,
  },
  { operationId: 'listSnapshots', path: '/projects/1/snapshots', as: 'admin', status: 200 },
  { operationId: 'deleteSnapshot', path: '/projects/1/snapshots/1', as: 'admin', status: 204 },
  { operationId: 'deleteSnapshot', path: '/projects/1/snapshots/1', as: 'developer', status: 403 },
  { operationId: 'deleteSnapshot', path: '/projects/1/snapshots/99', as: 'dba', status: 404 },
  {
    operationId: 'createSnapshotUpload',
    path: '/projects/2/snapshot-uploads',
    as: 'admin',
    body: { fileName: 'visits.dump', sizeBytes: 5, lastModified: 0 },
    status: 200,
  },
  {
    operationId: 'createSnapshotUpload',
    path: '/projects/2/snapshot-uploads',
    as: 'dba',
    body: { fileName: 'visits.dump', sizeBytes: 3 * 1024 ** 3, lastModified: 0 },
    status: 422,
  },
  {
    operationId: 'uploadSnapshotPart',
    path: '/projects/2/snapshot-uploads/{uploadId}?offset=1',
    as: 'dba',
    body: 'PGDMP',
    status: 409,
    before: [
      {
        operationId: 'createSnapshotUpload',
        path: '/projects/2/snapshot-uploads',
        as: 'dba',
        body: { fileName: 'visits.dump', sizeBytes: 5, lastModified: 0 },
        status: 200,
      },
    ],
  },
  {
    operationId: 'completeSnapshotUpload',
    path: '/projects/2/snapshot-uploads/{uploadId}/complete',
    as: 'dba',
    status: 201,
    before: [
      {
        operationId: 'createSnapshotUpload',
        path: '/projects/2/snapshot-uploads',
        as: 'dba',
        body: { fileName: 'visits.dump', sizeBytes: 5, lastModified: 0 },
        status: 200,
      },
      {
        operationId: 'uploadSnapshotPart',
        path: '/projects/2/snapshot-uploads/{uploadId}?offset=0',
        body: 'PGDMP',
        status: 200,
      },
    ],
  },
  {
    operationId: 'cancelSnapshotUpload',
    path: '/projects/2/snapshot-uploads/{uploadId}',
    as: 'dba',
    status: 204,
    before: [
      {
        operationId: 'createSnapshotUpload',
        path: '/projects/2/snapshot-uploads',
        as: 'dba',
        body: { fileName: 'visits.dump', sizeBytes: 5, lastModified: 0 },
        status: 200,
      },
    ],
  },
  { operationId: 'cancelSnapshotUpload', path: '/projects/2/snapshot-uploads/none', as: 'dba', status: 404 },
  // users
  { operationId: 'listUsers', path: '/users', as: 'admin', status: 200 },
  { operationId: 'listUsers', path: '/users', as: 'developer', status: 403 },
  { operationId: 'listUsers', path: '/users?page=1&size=2', as: 'admin', status: 200 },
  { operationId: 'listUsers', path: '/users?size=0', as: 'admin', status: 422 },
  {
    operationId: 'addUser',
    path: '/users',
    as: 'admin',
    body: {
      email: 'n@example.org',
      fullName: 'Nina Ivanova',
      roles: ['DEVELOPER'],
      temporaryPassword: 'temporary-pass-1',
    },
    status: 201,
  },
  {
    operationId: 'addUser',
    path: '/users',
    as: 'admin',
    body: {
      email: 'developer@example.org',
      fullName: 'X',
      roles: ['DEVELOPER'],
      temporaryPassword: 'temporary-pass-1',
    },
    status: 409,
  },
  { operationId: 'deactivateUser', path: '/users/3', as: 'admin', body: { active: false }, status: 200 },
  { operationId: 'deactivateUser', path: '/users/4', as: 'admin', body: { active: false }, status: 409 },
  { operationId: 'deactivateUser', path: '/users/99', as: 'admin', body: { active: false }, status: 404 },
  { operationId: 'deactivateUser', path: '/users/3', as: 'developer', body: { active: false }, status: 403 },
  { operationId: 'deactivateUser', path: '/users/3', as: 'admin', body: { active: true }, status: 422 },
  {
    operationId: 'setUserRoles',
    path: '/users/2/roles',
    as: 'admin',
    body: { roles: ['DEVELOPER'] },
    status: 200,
  },
  { operationId: 'setUserRoles', path: '/users/4/roles', as: 'admin', body: { roles: ['DBA'] }, status: 409 },
  {
    operationId: 'setUserRoles',
    path: '/users/99/roles',
    as: 'admin',
    body: { roles: ['DBA'] },
    status: 404,
  },
  {
    operationId: 'setUserRoles',
    path: '/users/2/roles',
    as: 'developer',
    body: { roles: ['DBA'] },
    status: 403,
  },
  { operationId: 'setUserRoles', path: '/users/2/roles', as: 'admin', body: { roles: [] }, status: 422 },
  { operationId: 'listRoles', path: '/roles', as: 'developer', status: 200 },
  // models of the assistant (ADR 0054): the static demo cannot store a key
  { operationId: 'getAssistantSettings', path: '/assistant/settings', as: 'admin', status: 200 },
  { operationId: 'getAssistantSettings', path: '/assistant/settings', as: 'developer', status: 403 },
  {
    operationId: 'saveAssistantModel',
    path: '/assistant/settings/primary',
    as: 'admin',
    body: { provider: 'OPENAI', model: 'gpt-4.1-mini', apiKey: 'sk-EXAMPLE-not-a-real-key' },
    status: 503,
  },
  {
    operationId: 'saveAssistantModel',
    path: '/assistant/settings/primary',
    as: 'admin',
    body: { provider: 'OPENAI', model: ' ' },
    status: 422,
  },
  {
    operationId: 'saveAssistantModel',
    path: '/assistant/settings/primary',
    as: 'dba',
    body: { provider: 'OPENAI', model: 'gpt-4.1-mini' },
    status: 403,
  },
  { operationId: 'removeAssistantModel', path: '/assistant/settings/fallback', as: 'admin', status: 200 },
  {
    operationId: 'testAssistantModel',
    path: '/assistant/settings/primary/test',
    as: 'admin',
    body: { provider: 'OPENAI', model: 'gpt-4.1-mini' },
    status: 200,
  },
  // assistant (ADR 0046): off or unavailable in the static demo
  { operationId: 'getAssistant', path: '/assistant', as: 'developer', status: 404 },
  {
    operationId: 'createConversation',
    path: '/projects/1/assistant/conversations',
    as: 'developer',
    body: { problemId: 101 },
    status: 503,
  },
  {
    operationId: 'getConversation',
    path: '/assistant/conversations/3f0c1a52-7c1e-4a8f-9f5e-2b8f0e4c9d11',
    as: 'developer',
    status: 404,
  },
  {
    operationId: 'sendMessage',
    path: '/assistant/conversations/3f0c1a52-7c1e-4a8f-9f5e-2b8f0e4c9d11/messages',
    as: 'developer',
    body: { text: 'Why is this slow?' },
    status: 503,
  },
  {
    operationId: 'sendFeedback',
    path: '/assistant/conversations/3f0c1a52-7c1e-4a8f-9f5e-2b8f0e4c9d11/messages/3f0c1a52-7c1e-4a8f-9f5e-2b8f0e4c9d12/feedback',
    as: 'developer',
    body: { rating: 'UP' },
    status: 404,
  },
  // unknown ids (404) for every operation with an id in the path
  { operationId: 'getConnection', path: '/projects/99/connection', as: 'developer', status: 404 },
  { operationId: 'createAccessKey', path: '/projects/99/access-key', as: 'admin', status: 404 },
  { operationId: 'listEndpoints', path: '/projects/99/endpoints', as: 'developer', status: 404 },
  { operationId: 'listMembers', path: '/projects/99/members', as: 'developer', status: 404 },
  { operationId: 'listSuggestions', path: '/projects/99/suggestions', as: 'developer', status: 404 },
  { operationId: 'listVerifications', path: '/projects/99/verifications', as: 'developer', status: 404 },
  { operationId: 'listSnapshots', path: '/projects/99/snapshots', as: 'developer', status: 404 },
  {
    operationId: 'addSnapshot',
    path: '/projects/99/snapshots',
    as: 'dba',
    body: { fileName: 'petclinic.dump' },
    status: 404,
  },
  {
    operationId: 'decide',
    path: '/suggestions/999/decision',
    as: 'tech.lead',
    body: { decision: 'REOPEN', expectedStatus: 'ACCEPTED' },
    status: 404,
  },
  {
    operationId: 'getVerificationOptions',
    path: '/suggestions/999/verification-options',
    as: 'developer',
    status: 404,
  },
  {
    operationId: 'startVerification',
    path: '/suggestions/999/verifications',
    as: 'developer',
    body: { snapshotId: 1, workloadId: 'x|24h', repetitions: 10 },
    status: 404,
  },
  {
    operationId: 'cancelVerification',
    path: '/verifications/999',
    as: 'developer',
    body: { status: 'CANCELLED' },
    status: 404,
  },
];

/**
 * Operations of the contract the mock does not serve, each with the reason. Empty: the mock serves every
 * operation. Add an entry only with a reason and an issue.
 */
const noAssistant =
  'the static demo has no language model (ADR 0046): the mock answers like a server with the assistant off (404) ' +
  'or unable to answer (503); real answers are covered by qopt-api AssistantApiIT and ApiExamplesIT';
const allowedGaps: Record<string, string> = {
  returnFromGitHub: 'a redirect for the browser, which the demo never sends to GitHub (ADR 0102)',
  getAssistant: noAssistant,
  createConversation: noAssistant,
  getConversation: noAssistant,
  sendMessage: noAssistant,
  sendFeedback: noAssistant,
  saveAssistantModel:
    'the static demo cannot store an encrypted key, so saving a model answers 503 (ADR 0054)',
};

/**
 * Answers of the mock that the contract does not list yet, each with the reason. They are validated against the
 * shared response of that status. A test fails when the contract starts listing one, so the entry is removed then.
 */
const notInContractYet: Record<string, { response: string; reason: string }> = {};

const secured = (op: Operation) => op.security === undefined || op.security.length > 0;

/** The documented answer for a status: listed, implied by the session requirement (401), or a listed gap. */
function documentedResponse(op: Operation, status: number): Response | undefined {
  const listed = op.responses[String(status)];
  if (listed) return listed;
  // The global security requirement implies 401 for a guest even where an operation does not repeat it.
  if (status === 401 && secured(op)) return { $ref: '#/components/responses/Unauthorized' };
  const gap = notInContractYet[`${op.operationId} ${status}`];
  return gap ? { $ref: `#/components/responses/${gap.response}` } : undefined;
}

const validated = new Set<string>();

/** The JSON data of the first event of a text/event-stream response (the stream stays open, so it is cancelled). */
async function firstEventData(response: globalThis.Response): Promise<unknown[]> {
  const reader = response.body!.getReader();
  const decoder = new TextDecoder();
  let text = '';
  while (!text.includes('\n\n')) {
    const { value, done } = await reader.read();
    if (done) break;
    text += decoder.decode(value, { stream: true });
  }
  // not awaited: cancelling a stream the mock keeps open does not settle in every runtime
  void reader.cancel().catch(() => undefined);
  const event = text.split('\n\n')[0] ?? '';
  const data = event
    .split('\n')
    .filter((line) => line.startsWith('data:'))
    .map((line) => line.slice(5).trimStart())
    .join('\n');
  expect(data, 'an event with data').not.toBe('');
  return [JSON.parse(data) as unknown];
}

async function send(operationId: string, c: Omit<Case, 'operationId' | 'before'>) {
  const target = byId.get(operationId);
  if (!target) throw new Error(`Operation ${operationId} is not in the contract`);
  if (c.as === null) sessionStorage.removeItem('qopt.mock.session');
  else if (c.as) sessionStorage.setItem('qopt.mock.session', String(users[c.as]));
  // the id of the upload that an earlier step started
  const path = c.path.replace('{uploadId}', db.uploads[0]?.id ?? '');
  const binary = typeof c.body === 'string';
  const response = await fetch(`${location.origin}/api/v1${path}`, {
    method: target.method.toUpperCase(),
    headers:
      c.body === undefined
        ? {}
        : { 'Content-Type': binary ? 'application/octet-stream' : 'application/json' },
    body: c.body === undefined ? null : binary ? (c.body as string) : JSON.stringify(c.body),
  });
  expect(response.status, `${operationId} ${c.path}`).toBe(c.status);
  const documented = documentedResponse(target.op, response.status);
  expect(
    documented,
    `${operationId}: status ${response.status} is not documented in the contract`,
  ).toBeDefined();
  const spec = resolveResponse(documented!);
  const media = Object.entries(spec.content ?? {});
  if (media.length === 0) {
    expect(await response.text(), `${operationId}: ${response.status} has no body in the contract`).toBe('');
    if (response.status < 300) validated.add(operationId);
    return;
  }
  const type = (response.headers.get('Content-Type') ?? '').split(';')[0]!.trim();
  const match = media.find(([name]) => name === type);
  expect(
    match,
    `${operationId}: content type "${type}" not in ${media.map(([n]) => n).join(', ')}`,
  ).toBeDefined();
  // Server-Sent Events: the schema is that of the data of each event; the first event is read, then the stream closed.
  const bodies: unknown[] =
    type === 'text/event-stream' ? await firstEventData(response) : [await response.json()];
  const validate = validatorFor(`${operationId} ${response.status} ${type}`, match![1].schema);
  for (const body of bodies) {
    const ok = validate(body);
    expect(
      ok ? [] : ajv.errorsText(validate.errors, { separator: '\n' }).split('\n'),
      `${operationId} ${c.path}`,
    ).toEqual([]);
  }
  if (response.status < 300) validated.add(operationId);
}

describe('mock API against docs/api/openapi.yaml (issue #120)', () => {
  it('has a mock handler for every operation of the contract, or a listed gap', () => {
    const missing = operations
      .filter(({ method, path }) => !handlerRoutes.some((h) => h.method === method && h.path === toMsw(path)))
      .map(({ op }) => op.operationId)
      .filter((id) => !(id in allowedGaps));
    expect(missing).toEqual([]);
  });

  it('serves only operations of the contract', () => {
    const extra = handlerRoutes.filter(
      (h) => !operations.some(({ method, path }) => h.method === method && h.path === toMsw(path)),
    );
    expect(extra).toEqual([]);
  });

  it.each(cases.map((c) => [`${c.operationId} ${c.status} (${c.path})`, c] as const))(
    '%s matches the contract',
    async (_name, c) => {
      for (const step of c.before ?? []) await send(step.operationId ?? c.operationId, step);
      await send(c.operationId, c);
    },
  );

  it.each(operations.filter(({ op }) => secured(op)).map((o) => [o.op.operationId, o] as const))(
    '%s answers 401 to a guest (session cookie required)',
    async (operationId, { method, path }) => {
      await send(operationId, {
        path: path.replace(/\{\w+\}/g, '1'),
        as: null,
        ...(method === 'post' || method === 'put' || method === 'patch' ? { body: {} } : {}),
        status: 401,
      });
    },
  );

  it('lists only gaps the contract still has', () => {
    const nowDocumented = Object.keys(notInContractYet).filter((key) => {
      const [id, status] = key.split(' ');
      return Boolean(byId.get(id!)?.op.responses[status!]);
    });
    expect(nowDocumented).toEqual([]);
  });

  it('has the problem types of the server (ADR 0084)', () => {
    const read = (path: string): unknown => JSON.parse(readFileSync(resolve(process.cwd(), path), 'utf8'));
    expect(read('src/mocks/problem-types.json')).toEqual(
      read('../qopt-service-commons/src/main/resources/qopt/problem-types.json'),
    );
  });

  // Runs after the cases above (tests in a file run in order).
  it('validated a success answer of every operation that is not a listed gap', () => {
    const notValidated = operations
      .map(({ op }) => op.operationId)
      .filter((id) => !validated.has(id) && !(id in allowedGaps));
    expect(notValidated).toEqual([]);
    expect(validated.size).toBe(operations.length - Object.keys(allowedGaps).length);
  });
});
