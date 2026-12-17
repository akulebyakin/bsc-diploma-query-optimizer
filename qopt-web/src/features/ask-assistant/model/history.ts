/**
 * The assistant conversations this browser has seen, per user and project (ADR 0052). The server keeps a conversation
 * for its lifetime (24 hours after the last message, ADR 0046) but has no list of them; this index holds only the ids,
 * the pinned problem, a short title and the time of the last answer, never the messages. Opening an entry reads the
 * conversation from the server; an expired one (404) is forgotten.
 */
export interface HistoryEntry {
  id: string;
  problemId: number | null;
  /** The first question as shown in the panel, shortened. */
  title: string;
  /** ISO time of the last answer. */
  updatedAt: string;
}

const MAX_ENTRIES = 30;
const MAX_TITLE = 80;
const key = (userId: number, projectId: number) => `qopt.assistant.history.${userId}.${projectId}`;

export function readHistory(userId: number, projectId: number): HistoryEntry[] {
  try {
    const value: unknown = JSON.parse(localStorage.getItem(key(userId, projectId)) ?? '[]');
    if (!Array.isArray(value)) return [];
    return value.filter(
      (e): e is HistoryEntry =>
        typeof e === 'object' && e !== null && typeof (e as HistoryEntry).id === 'string',
    );
  } catch {
    return [];
  }
}

function write(userId: number, projectId: number, entries: HistoryEntry[]) {
  try {
    localStorage.setItem(key(userId, projectId), JSON.stringify(entries.slice(0, MAX_ENTRIES)));
  } catch {
    // storage blocked or full: the history is simply not kept
  }
}

export function shortTitle(text: string): string {
  const line = text.replace(/\s+/g, ' ').trim();
  return line.length <= MAX_TITLE ? line : `${line.slice(0, MAX_TITLE - 1).trimEnd()}…`;
}

/** Puts the conversation first; an entry it already has keeps its title. */
export function rememberConversation(
  userId: number,
  projectId: number,
  entry: { id: string; problemId: number | null; title: string; updatedAt: string },
): HistoryEntry[] {
  const all = readHistory(userId, projectId);
  const old = all.find((e) => e.id === entry.id);
  const next = [
    { ...entry, title: old?.title ?? shortTitle(entry.title) },
    ...all.filter((e) => e.id !== entry.id),
  ];
  write(userId, projectId, next);
  return next;
}

export function forgetConversation(userId: number, projectId: number, id: string): HistoryEntry[] {
  const next = readHistory(userId, projectId).filter((e) => e.id !== id);
  write(userId, projectId, next);
  return next;
}

/** The most recent conversation about the problem, if this browser has one. */
export function latestAbout(userId: number, projectId: number, problemId: number): HistoryEntry | undefined {
  return readHistory(userId, projectId).find((e) => e.problemId === problemId);
}
