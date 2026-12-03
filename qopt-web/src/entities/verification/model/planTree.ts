/**
 * Execution plans as trees and their comparison (ADR 0043). The input is the text of `EXPLAIN (FORMAT JSON)` as the
 * replay records it; plans without `ANALYZE` have estimates only, so actual time is optional.
 */

export interface PlanCondition {
  name: string;
  value: string;
}

export interface PlanNode {
  type: string;
  relation?: string;
  alias?: string;
  index?: string;
  joinType?: string;
  startupCost?: number;
  totalCost?: number;
  rows?: number;
  /** Only in a plan with ANALYZE. */
  actualTotalTimeMs?: number;
  actualRows?: number;
  loops?: number;
  /** Only in a plan with BUFFERS: shared pages found in the cache and read from disk. */
  sharedHit?: number;
  sharedRead?: number;
  conditions: PlanCondition[];
  children: PlanNode[];
}

/** Same: the other plan has the same node at this path; changed: another node; only-*: no node there. */
export type NodeMark = 'same' | 'changed' | 'only-before' | 'only-after';

export interface ComparedNode {
  node: PlanNode;
  mark: NodeMark;
  /** For a node marked same: the planner's estimate differs from the other plan's. */
  estimateChanged: boolean;
  /** Node at the same path in the other plan, if any. */
  other?: PlanNode;
  children: ComparedNode[];
}

export interface PlanComparison {
  before: ComparedNode | null;
  after: ComparedNode | null;
  /** Positions with another node in each plan, nodes only before, nodes only after. */
  changed: number;
  onlyBefore: number;
  onlyAfter: number;
}

const CONDITION_KEYS = [
  'Index Cond',
  'Recheck Cond',
  'Hash Cond',
  'Merge Cond',
  'Join Filter',
  'Filter',
  'Sort Key',
  'Group Key',
] as const;

type Json = Record<string, unknown>;

const isObject = (v: unknown): v is Json => typeof v === 'object' && v !== null && !Array.isArray(v);
const str = (v: unknown) => (typeof v === 'string' && v !== '' ? v : undefined);
const num = (v: unknown) => (typeof v === 'number' && Number.isFinite(v) ? v : undefined);

function node(raw: Json): PlanNode {
  const conditions: PlanCondition[] = [];
  for (const name of CONDITION_KEYS) {
    const value = raw[name];
    if (typeof value === 'string') conditions.push({ name, value });
    else if (Array.isArray(value)) conditions.push({ name, value: value.map(String).join(', ') });
  }
  const children = Array.isArray(raw['Plans']) ? raw['Plans'].filter(isObject).map(node) : [];
  return {
    type: str(raw['Node Type']) ?? 'Unknown node',
    relation: str(raw['Relation Name']),
    alias: str(raw['Alias']),
    index: str(raw['Index Name']),
    joinType: str(raw['Join Type']),
    startupCost: num(raw['Startup Cost']),
    totalCost: num(raw['Total Cost']),
    rows: num(raw['Plan Rows']),
    actualTotalTimeMs: num(raw['Actual Total Time']),
    actualRows: num(raw['Actual Rows']),
    loops: num(raw['Actual Loops']),
    sharedHit: num(raw['Shared Hit Blocks']),
    sharedRead: num(raw['Shared Read Blocks']),
    conditions,
    children,
  };
}

/** The root node of an `EXPLAIN (FORMAT JSON)` text, or null when the text is not such a plan. */
export function parsePlan(text: string | null | undefined): PlanNode | null {
  if (!text) return null;
  let parsed: unknown;
  try {
    parsed = JSON.parse(text);
  } catch {
    return null;
  }
  const first: unknown = Array.isArray(parsed) ? (parsed as unknown[])[0] : parsed;
  if (!isObject(first) || !isObject(first['Plan'])) return null;
  return node(first['Plan']);
}

/** Whether any node of the plan has actual time (EXPLAIN ANALYZE, ADR 0044). */
export function hasActualTime(n: PlanNode | null): boolean {
  return n !== null && (n.actualTotalTimeMs !== undefined || n.children.some(hasActualTime));
}

/** One line naming the node, e.g. "Index Scan using owners_last_name_idx on owners o". */
export function nodeTitle(n: PlanNode): string {
  const parts = [n.joinType && n.type !== 'Hash' ? `${n.type} (${n.joinType})` : n.type];
  if (n.index) parts.push(`using ${n.index}`);
  if (n.relation) parts.push(`on ${n.relation}${n.alias && n.alias !== n.relation ? ` ${n.alias}` : ''}`);
  return parts.join(' ');
}

const identity = (n: PlanNode) => [n.type, n.relation ?? '', n.index ?? '', n.joinType ?? ''].join('|');

function only(n: PlanNode, mark: NodeMark): ComparedNode {
  return { node: n, mark, estimateChanged: false, children: n.children.map((c) => only(c, mark)) };
}

function compare(n: PlanNode, other: PlanNode | undefined, side: 'before' | 'after'): ComparedNode {
  if (!other) return only(n, side === 'before' ? 'only-before' : 'only-after');
  const same = identity(n) === identity(other);
  return {
    node: n,
    other,
    mark: same ? 'same' : 'changed',
    estimateChanged: same && (n.totalCost !== other.totalCost || n.rows !== other.rows),
    children: n.children.map((c, i) => compare(c, other.children[i], side)),
  };
}

function count(c: ComparedNode | null, mark: NodeMark): number {
  if (!c) return 0;
  return (c.mark === mark ? 1 : 0) + c.children.reduce((sum, child) => sum + count(child, mark), 0);
}

/** Matches nodes by position (the same path of child indexes) and marks those that differ (ADR 0043). */
export function comparePlans(before: PlanNode | null, after: PlanNode | null): PlanComparison {
  const b = before ? compare(before, after ?? undefined, 'before') : null;
  const a = after ? compare(after, before ?? undefined, 'after') : null;
  return {
    before: b,
    after: a,
    changed: count(b, 'changed'),
    onlyBefore: count(b, 'only-before'),
    onlyAfter: count(a, 'only-after'),
  };
}
