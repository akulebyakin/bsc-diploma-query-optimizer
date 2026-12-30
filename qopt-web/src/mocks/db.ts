import type {
  AgentKey,
  AnalysisSummary,
  ProjectRepository,
  PullRequest,
  ScenarioVersion,
  SnapshotUpload,
} from '@/shared/api/types';
import {
  initialProblems,
  initialProjects,
  initialSnapshots,
  initialSuggestions,
  initialUsers,
  initialVerifications,
} from './data';

function fresh() {
  return {
    users: initialUsers(),
    projects: initialProjects(),
    snapshots: initialSnapshots(),
    problems: initialProblems(),
    suggestions: initialSuggestions(),
    verifications: initialVerifications(),
    /** Latest analysis run per project, recorded by POST /projects/{id}/analyses (none at start). */
    analyses: {} as Record<number, AnalysisSummary>,
    /** connection polls per project after registration (WAITING -> LIVE on the 3rd). */
    connectionPolls: {} as Record<number, number>,
    /** progress polls per running verification. */
    verificationPolls: {} as Record<number, number>,
    /** stored scenario versions per suggestion, newest first (ADR 0042). */
    scenarios: {} as Record<number, ScenarioVersion[]>,
    /** agent keys of the profile page (ADR 0063) with their owner; the key itself is never kept. */
    agentKeys: [] as (AgentKey & { userId: number })[],
    /** unfinished uploads of database copies; only the bytes are counted, the file is not kept. */
    uploads: [] as (SnapshotUpload & { projectId: number })[],
    /** Fix plan (ADR 0091), oldest first. */
    fixPlan: [] as {
      id: number;
      projectId: number;
      problemId: number;
      /** null: the advice of the problem, without a suggestion. */
      suggestionId: number | null;
      addedAt: string;
      codeChangedAt: string | null;
      /** Who changed the code, and the merged pull request it came with (ADR 0107). */
      codeChangedBy?: string | null;
      /** The application started without the fix after it had worked (ADR 0114). */
      lostAt?: string | null;
      mergedPullRequest?: { number: number; url: string } | null;
    }[],
    /** Where the application of a project runs (ADR 0107). */
    applicationUrls: {} as Record<number, string | null>,
    /** GitHub repository per project (ADR 0092); the token is never kept. */
    repositories: {} as Record<number, ProjectRepository>,
    /** The person has signed in at GitHub (ADR 0102). */
    gitHubSignedIn: false,
    /** Newest pull request per project, and how often the plan was read since its last step. */
    pullRequests: {} as Record<number, { pullRequest: PullRequest; looks: number }>,
    nextId: 1000,
  };
}

/** In-memory database of the mock server; reset between unit tests and on page reload. */
export let db = fresh();

export function resetMockDb(): void {
  db = fresh();
}

export function nextId(): number {
  db.nextId += 1;
  return db.nextId;
}

/** The mock's stand-in for the SESSION cookie: id of the signed-in demo user (sessionStorage, survives reloads). */
export const SESSION_KEY = 'qopt.mock.session';
