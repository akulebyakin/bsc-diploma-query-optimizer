import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import type { VerificationResult } from '@/shared/api';
import { WholeRequest } from './WholeRequest';

const plan = JSON.stringify([{ Plan: { 'Node Type': 'Seq Scan', 'Relation Name': 'visits' } }]);

function result(patch: Partial<VerificationResult>): VerificationResult {
  return {
    verdict: 'IMPROVES',
    plans: [{ label: 'child -> batch', sqlBefore: 'c', sqlAfter: 'b', before: plan, after: plan }],
    queries: [
      { label: 'parent', sql: 'select p', before: { runs: 1, ms: 1 }, after: { runs: 1, ms: 1 } },
      { label: 'child', sql: 'select c', before: { runs: 3.5, ms: 9 }, after: null },
      { label: 'batch', sql: 'select b', before: null, after: { runs: 1, ms: 1.5 } },
    ],
    ...patch,
  } as VerificationResult;
}
const cells = (row: HTMLElement) =>
  within(row)
    .getAllByRole('cell')
    .map((c) => c.textContent);
const barOf = (cell: HTMLElement | undefined) => cell?.querySelector('i');

describe('WholeRequest (ADR 0108)', () => {
  it('compares the whole request: every query with its runs and time, then the total', () => {
    render(<WholeRequest result={result({})} />);
    const [, parent, child, batch, total] = screen.getAllByRole('row');
    expect(cells(parent!)).toEqual(['First queryselect p', '1×1.00 ms', '1×1.00 ms']);
    expect(cells(child!)).toEqual(['Repeated queryselect c', '3.5×9.00 ms', '–']);
    expect(cells(batch!)).toEqual(['One query for allselect b', '–', '1×1.50 ms']);
    expect(cells(total!)).toEqual(['Total', '4.5×10.0 ms', '2×2.50 ms']);
    const after = barOf(within(total!).getAllByRole('cell')[2]);
    expect(after).toHaveStyle({ width: '25%' });
    expect(after).toHaveAttribute('data-tone', 'good');
  });

  it('shows a fix that is slower as slower', () => {
    render(
      <WholeRequest
        result={result({
          verdict: 'DEGRADES',
          queries: [
            { label: 'statement 1', sql: 's', before: { runs: 1, ms: 2 }, after: { runs: 1, ms: 4 } },
          ],
        })}
      />,
    );
    const total = within(screen.getAllByRole('row')[2]!).getAllByRole('cell');
    expect(barOf(total[1])).toHaveStyle({ width: '50%' });
    expect(barOf(total[2])).toHaveStyle({ width: '100%' });
    expect(barOf(total[2])).toHaveAttribute('data-tone', 'bad');
  });

  it('gives an uncertain result no colour', () => {
    render(<WholeRequest result={result({ verdict: 'INCONCLUSIVE' })} />);
    const total = within(screen.getAllByRole('row')[4]!).getAllByRole('cell');
    expect(barOf(total[2])).not.toHaveAttribute('data-tone');
  });

  it('keeps the PostgreSQL plans closed below', async () => {
    render(<WholeRequest result={result({})} />);
    const plans = screen.getByText('PostgreSQL plans').closest('details');
    expect(plans).not.toHaveAttribute('open');
    await userEvent.click(screen.getByText('PostgreSQL plans'));
    expect(plans).toHaveAttribute('open');
  });

  it('shows the plans alone for a result stored without the queries', () => {
    render(<WholeRequest result={result({ queries: [] })} />);
    expect(screen.queryByRole('table')).not.toBeInTheDocument();
    expect(screen.getByRole('region', { name: 'Plans of child -> batch' })).toBeInTheDocument();
  });
});
