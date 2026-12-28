import { render, screen, within } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import type { PlanPair } from '@/shared/api';
import { PlanComparison } from './PlanComparison';

const explain = (plan: object) => JSON.stringify([{ Plan: plan }]);
const seq = explain({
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
  'Startup Cost': 5.3,
  'Total Cost': 412.6,
  'Plan Rows': 120,
  Plans: [{ 'Node Type': 'Bitmap Index Scan', 'Index Name': 'owners_last_name_idx', 'Total Cost': 5.27 }],
});

const pair = (patch: Partial<PlanPair>): PlanPair => ({
  label: 'statement 1',
  sqlBefore: 'select 1',
  sqlAfter: 'select 1',
  before: seq,
  after: bitmap,
  ...patch,
});

describe('PlanComparison (ADR 0043)', () => {
  it('shows both plans as trees and marks the changed and the new node in text', () => {
    render(<PlanComparison pairs={[pair({})]} />);
    const plans = screen.getByRole('region', { name: 'Plans of statement 1' });
    expect(within(plans).getByText('Nodes: 1 changed, 1 only after')).toBeInTheDocument();
    const before = within(plans).getByRole('list', { name: 'Plan tree before' });
    expect(within(before).getByText('Seq Scan on owners o')).toBeInTheDocument();
    expect(within(before).getByText('Changed')).toBeInTheDocument();
    expect(within(before).getByText('cost 0.00..2137.00 · 120 rows (estimated)')).toBeInTheDocument();
    expect(within(before).getByText("((last_name)::text ~~ 'Dav%'::text)")).toBeInTheDocument();
    const after = within(plans).getByRole('list', { name: 'Plan tree after' });
    expect(within(after).getByText('Bitmap Index Scan using owners_last_name_idx')).toBeInTheDocument();
    expect(within(after).getByText('Only after')).toBeInTheDocument();
    expect(screen.getByText(/EXPLAIN without ANALYZE, so no actual time/)).toBeInTheDocument();
  });

  it('labels the N+1 pair and shows the batch statement only when it differs', () => {
    render(
      <PlanComparison
        pairs={[
          pair({ label: 'parent', before: seq, after: seq }),
          pair({
            label: 'child -> batch',
            sqlBefore: 'select c',
            sqlAfter: 'select b',
            before: seq,
            after: seq,
          }),
        ]}
      />,
    );
    expect(
      within(screen.getByRole('region', { name: 'Plans of parent' })).getByText(
        'Same plan shape before and after',
      ),
    ).toBeInTheDocument();
    const batch = screen.getByRole('region', { name: 'Plans of child -> batch' });
    expect(within(batch).getByText('select c')).toBeInTheDocument();
    expect(within(batch).getByText('select b')).toBeInTheDocument();
    // Code stands in a block with "Copy" (principle 4 of the UX specification).
    expect(screen.getByRole('button', { name: 'Copy the query of parent' })).toBeInTheDocument();
    expect(within(batch).getByRole('button', { name: 'Copy the query before' })).toBeInTheDocument();
    expect(within(batch).getByRole('button', { name: 'Copy the query after' })).toBeInTheDocument();
    expect(within(batch).queryByText('Changed')).not.toBeInTheDocument();
  });

  it('shows actual time when the plan has ANALYZE, and a text plan or a missing side as such', () => {
    render(
      <PlanComparison
        pairs={[
          pair({
            before: explain({
              'Node Type': 'Seq Scan',
              'Total Cost': 1,
              'Plan Rows': 1,
              'Actual Total Time': 0.512,
              'Actual Rows': 3,
              'Actual Loops': 2,
              'Shared Hit Blocks': 9,
            }),
            after: null,
          }),
          pair({ label: 'statement 2', before: 'Seq Scan on owners', after: 'Index Scan on owners' }),
        ]}
      />,
    );
    expect(screen.getByText(/actual 0.512 ms · 3 rows · 2 loops/)).toBeInTheDocument();
    expect(screen.getByText(/buffers 9 hit, 0 read/)).toBeInTheDocument();
    expect(screen.getByText(/one EXPLAIN \(ANALYZE, BUFFERS\) execution/)).toBeInTheDocument();
    expect(screen.queryByText(/so no actual time/)).not.toBeInTheDocument();
    expect(screen.getByText('Only before')).toBeInTheDocument();
    expect(screen.getByText('Not recorded')).toBeInTheDocument();
    const text = screen.getByRole('region', { name: 'Plans of statement 2' });
    expect(within(text).getByText('Seq Scan on owners')).toBeInTheDocument();
    expect(within(text).queryByText(/Nodes:/)).not.toBeInTheDocument();
  });

  it('says so when no plan was recorded', () => {
    render(<PlanComparison pairs={[]} />);
    expect(screen.getByText('Not recorded')).toBeInTheDocument();
  });
});
