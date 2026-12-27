import type { ProblemDetail } from '@/shared/api';
import { formatCount, formatQueries, formatSeconds } from '@/shared/lib/format';

/** The worker's number of a fact ("1,200" or "27.5"); null when the check did not write it. */
export function factNumber(p: ProblemDetail, name: string): number | null {
  const value = p.facts.find((f) => f.name === name)?.value;
  if (value === undefined) return null;
  const n = Number(value.replace(/,/g, ''));
  return Number.isFinite(n) ? n : null;
}

export const factText = (p: ProblemDetail, name: string) => p.facts.find((f) => f.name === name)?.value;

/** What a statement works on: "visits by pet_id". Reads the normalized SQL only as far as a short name needs. */
export function describeStatement(sql: string): { table: string | null; by: string | null } {
  const table = /\b(?:from|into|update)\s+([\w."]+)/i.exec(sql)?.[1]?.replace(/"/g, '').split('.').pop();
  const where = /\bwhere\b([\s\S]*)/i.exec(sql)?.[1] ?? '';
  const by = /(?:[\w"]+\.)*"?(\w+)"?\s*(?:=|<|>|\bin\b|\blike\b|\bilike\b|~)/i.exec(where)?.[1];
  return { table: table ?? null, by: by ?? null };
}

/** "query" for a read, the verb for a write: the headline says what is repeated. */
export function statementNoun(p: ProblemDetail): string {
  return /^\s*(insert|update|delete)\b/i.exec(p.query)?.[1]?.toLowerCase() ?? 'query';
}

const rows = (n: number) => formatCount(Math.round(n));

/** The problem in one sentence with its number (ADR 0081); the server's title when the type has no such sentence. */
export function headline(p: ProblemDetail): string {
  const n = p.measure ? p.measure.value : null;
  switch (p.type) {
    case 'CHATTY_REQUEST':
      return n === null ? p.title : `One request runs ${formatQueries(n)} database queries`;
    case 'N_PLUS_ONE':
    case 'REPEATED_QUERY': {
      const times = n ?? p.nPlusOne?.repeated;
      return times ? `The same ${statementNoun(p)} runs ${rows(times)} times in one request` : p.title;
    }
    case 'WRITE_ONE_BY_ONE':
      return n === null ? p.title : `${rows(n)} rows are written one by one in one request`;
    case 'SEQUENCE_PER_ROW':
      return n === null ? p.title : `One request asks for new ids ${rows(n)} times`;
    case 'FULL_SCAN':
      return p.fullScan
        ? `The database reads all ${rows(p.fullScan.tableRows)} rows of ${p.fullScan.table.split('.').pop()}`
        : p.title;
    case 'PAGE_COUNT_SCAN':
      return n === null ? p.title : `Every page view counts ${rows(n)} rows`;
    case 'UNBOUNDED_RESULT':
      return n === null ? p.title : `One query returns about ${rows(n)} rows`;
    case 'HELD_CONNECTION':
      return n === null ? p.title : `A connection is held for ${formatSeconds(n)} with almost no SQL`;
    case 'ROWS_READ_AGAIN':
      return n === null ? p.title : `Every run reads the same ${rows(n)} rows again`;
    default:
      return p.title;
  }
}

/** Requests of the endpoint the numbers come from. */
export const requestsMeasured = (p: ProblemDetail): number | null =>
  factNumber(p, 'requests') ??
  p.nPlusOne?.affectedRequests ??
  factNumber(p, 'affected_requests') ??
  p.trace?.before.requests ??
  null;

/** Average database time of the finding in one request, ms. */
export function timePerRequest(p: ProblemDetail): number | null {
  const requests = requestsMeasured(p);
  return requests && p.totalDurationMs > 0 ? p.totalDurationMs / requests : null;
}
