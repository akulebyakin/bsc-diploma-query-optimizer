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
    /** connection polls per project after registration or a new key (WAITING -> RECEIVING on the 3rd). */
    connectionPolls: {} as Record<number, number>,
    /** progress polls per running verification. */
    verificationPolls: {} as Record<number, number>,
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
