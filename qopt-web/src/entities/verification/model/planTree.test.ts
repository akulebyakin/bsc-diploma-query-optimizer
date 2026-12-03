import { describe, expect, it } from 'vitest';
import { comparePlans, hasActualTime, nodeTitle, parsePlan } from './planTree';

const explain = (plan: object) => JSON.stringify([{ Plan: plan }], null, 2);

const seqScan = explain({
  'Node Type': 'Seq Scan',
  'Relation Name': 'owners',
  Alias: 'o',
  'Startup Cost': 0,
  'Total Cost': 2137,
  'Plan Rows': 120,
  Filter: "((last_name)::text ~~ 'Dav%'::text)",
});

const bitmap = explain({
  'Node Type': 'Bitmap Heap Scan',
  'Relation Name': 'owners',
  Alias: 'o',
  'Startup Cost': 4.9,
  'Total Cost': 40.1,
  'Plan Rows': 120,
  'Recheck Cond': "((last_name)::text ~~ 'Dav%'::text)",
  Plans: [
    {
      'Node Type': 'Bitmap Index Scan',
      'Index Name': 'owners_last_name_idx',
      'Startup Cost': 0,
      'Total Cost': 4.87,
      'Plan Rows': 120,
      'Index Cond': "(((last_name)::text ~>=~ 'Dav'::text))",
    },
  ],
});

describe('parsePlan', () => {
  it('reads the node, its estimates, conditions and children', () => {
    const root = parsePlan(bitmap)!;
    expect(root.type).toBe('Bitmap Heap Scan');
    expect(root.totalCost).toBe(40.1);
    expect(root.rows).toBe(120);
    expect(root.actualTotalTimeMs).toBeUndefined();
    expect(root.conditions).toEqual([{ name: 'Recheck Cond', value: "((last_name)::text ~~ 'Dav%'::text)" }]);
    expect(root.children[0]!.index).toBe('owners_last_name_idx');
    expect(nodeTitle(root)).toBe('Bitmap Heap Scan on owners o');
    expect(nodeTitle(root.children[0]!)).toBe('Bitmap Index Scan using owners_last_name_idx');
  });

  it('reads actual time, rows and loops when the plan has ANALYZE', () => {
    const root = parsePlan(
      explain({ 'Node Type': 'Seq Scan', 'Actual Total Time': 1.25, 'Actual Rows': 3, 'Actual Loops': 2 }),
    )!;
    expect(root).toMatchObject({ actualTotalTimeMs: 1.25, actualRows: 3, loops: 2 });
    expect(hasActualTime(root)).toBe(true);
  });

  it('reads shared buffers and finds actual time in a child (ADR 0044)', () => {
    const root = parsePlan(
      explain({
        'Node Type': 'Hash',
        'Shared Hit Blocks': 4,
        'Shared Read Blocks': 1,
        Plans: [{ 'Node Type': 'Seq Scan', 'Actual Total Time': 0.2 }],
      }),
    )!;
    expect(root).toMatchObject({ sharedHit: 4, sharedRead: 1 });
    expect(hasActualTime(root)).toBe(true);
    expect(hasActualTime(parsePlan(seqScan))).toBe(false);
    expect(hasActualTime(null)).toBe(false);
  });

  it('joins list conditions and names the join type', () => {
    const root = parsePlan(
      explain({
        'Node Type': 'Hash Join',
        'Join Type': 'Left',
        'Hash Cond': '(a = b)',
        'Sort Key': ['x', 'y'],
      }),
    )!;
    expect(nodeTitle(root)).toBe('Hash Join (Left)');
    expect(root.conditions).toEqual([
      { name: 'Hash Cond', value: '(a = b)' },
      { name: 'Sort Key', value: 'x, y' },
    ]);
  });

  it('gives null for text that is not an EXPLAIN (FORMAT JSON) plan', () => {
    expect(parsePlan(null)).toBeNull();
    expect(parsePlan('')).toBeNull();
    expect(parsePlan('Seq Scan on owners  (cost=0.00..2137.00 rows=120 width=58)')).toBeNull();
    expect(parsePlan('[{"Query": 1}]')).toBeNull();
    expect(parsePlan('{"Plan": {}}')!.type).toBe('Unknown node');
  });
});

describe('comparePlans', () => {
  it('marks a replaced node as changed and a new child as only after', () => {
    const c = comparePlans(parsePlan(seqScan), parsePlan(bitmap));
    expect(c.before!.mark).toBe('changed');
    expect(c.after!.mark).toBe('changed');
    expect(c.after!.children[0]!.mark).toBe('only-after');
    expect(c).toMatchObject({ changed: 1, onlyBefore: 0, onlyAfter: 1 });
  });

  it('keeps the same node with another estimate as the same node and notes the estimate', () => {
    const cheaper = seqScan.replace('2137', '1000');
    const c = comparePlans(parsePlan(seqScan), parsePlan(cheaper));
    expect(c.before).toMatchObject({ mark: 'same', estimateChanged: true });
    expect(c).toMatchObject({ changed: 0, onlyBefore: 0, onlyAfter: 0 });
    const same = comparePlans(parsePlan(seqScan), parsePlan(seqScan));
    expect(same.after).toMatchObject({ mark: 'same', estimateChanged: false });
  });

  it('marks every node of a missing side as only on the other side', () => {
    const c = comparePlans(parsePlan(bitmap), null);
    expect(c.after).toBeNull();
    expect(c.before!.mark).toBe('only-before');
    expect(c.before!.children[0]!.mark).toBe('only-before');
    expect(c).toMatchObject({ changed: 0, onlyBefore: 2, onlyAfter: 0 });
  });
});
