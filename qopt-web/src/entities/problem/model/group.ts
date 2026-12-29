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

/** What a row of the list stands under: its endpoint, or that of the problem whose cause it shares (ADR 0111). */
export function endpointKey(p: ProblemSummary, rows: readonly ProblemSummary[]): string {
  const lead = rows.find((other) => other.id === p.leadProblemId) ?? p;
  return lead.endpoint ?? `problem ${lead.id}`;
}

/** Problems of one endpoint stand together: the first of them sets the place, a request with too many queries leads. */
export function byEndpoint<T extends ProblemSummary>(rows: readonly T[]): T[] {
  const blocks = new Map<string, T[]>();
  for (const p of rows) {
    const key = endpointKey(p, rows);
    blocks.set(key, [...(blocks.get(key) ?? []), p]);
  }
  return [...blocks.values()].flatMap((block) => {
    const heading = block.find((p) => partsOf(p, block).length > 0);
    if (!heading) return block;
    const parts = block.filter((p) => p !== heading);
    return [heading, ...parts];
  });
}
