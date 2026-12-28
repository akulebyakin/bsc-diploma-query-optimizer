import type { ProblemSummary, ProblemType } from '@/shared/api/types';

/** Problems of these types add queries to a request, so they are what "Too many queries per request" is made of. */
const PART_TYPES: readonly ProblemType[] = [
  'N_PLUS_ONE',
  'REPEATED_QUERY',
  'WRITE_ONE_BY_ONE',
  'SEQUENCE_PER_ROW',
];

type Member = Pick<ProblemSummary, 'type' | 'status' | 'endpoint'>;

export const isPartType = (type: ProblemType) => PART_TYPES.includes(type);

const mayBeGroup = (p: Member) => p.type === 'CHATTY_REQUEST' && p.status === 'OPEN' && p.endpoint !== null;

/** The problems to fix for a request with too many queries (ADR 0110); a rejected one stays visible as such. */
export function partsOf(group: Member, items: readonly ProblemSummary[]): ProblemSummary[] {
  if (!mayBeGroup(group)) return [];
  const parts = items.filter(
    (p) => isPartType(p.type) && p.endpoint === group.endpoint && p.status !== 'NOT_DETECTED',
  );
  // With nothing left to fix inside it, the request is a problem of its own again.
  return parts.some((p) => p.status === 'OPEN') ? parts : [];
}

/** "Too many queries per request" that the problem is a part of. */
export function groupOf(p: Member, items: readonly ProblemSummary[]): ProblemSummary | undefined {
  if (!isPartType(p.type) || p.status === 'NOT_DETECTED') return undefined;
  return items.find((g) => g.endpoint === p.endpoint && partsOf(g, items).length > 0);
}

/** The rows that are problems to fix: a group with its problems under it is their heading and is not counted. */
export const withoutGroups = (rows: readonly ProblemSummary[]) =>
  rows.filter((p) => partsOf(p, rows).length === 0);
