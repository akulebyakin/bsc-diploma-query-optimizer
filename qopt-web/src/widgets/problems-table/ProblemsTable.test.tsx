import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router';
import { describe, expect, it, vi } from 'vitest';
import { applyProblemFilters, defaultProblemFilters, type ProblemFilters } from '@/entities/problem';
import { initialProblems } from '@/mocks/data';
import type { ProblemSummary } from '@/shared/api';
import { formatCount } from '@/shared/lib/format';
import { ProblemsTable } from './ProblemsTable';

const items: ProblemSummary[] = initialProblems()
  .filter((p) => p.projectId === 1)
  .map((p) => ({ ...p, leadProblemId: p.id, activity: [1, 2, 3] }));

function setup({
  rows = items,
  compact = false,
  showStatus = false,
  selectedId = null,
  sort = 'share',
  order = 'desc',
}: {
  rows?: ProblemSummary[];
  compact?: boolean;
  showStatus?: boolean;
  selectedId?: number | null;
  sort?: ProblemFilters['sort'];
  order?: ProblemFilters['order'];
} = {}) {
  const onOpen = vi.fn();
  const onSort = vi.fn();
  const sorted = applyProblemFilters(rows, { ...defaultProblemFilters, status: 'ALL', sort, order });
  render(
    <MemoryRouter>
      <ProblemsTable
        items={sorted}
        selectedId={selectedId}
        compact={compact}
        showStatus={showStatus}
        sort={sort}
        order={order}
        hrefFor={(id) => `/projects/1/problems/${id}`}
        onOpen={onOpen}
        onSort={onSort}
      />
    </MemoryRouter>,
  );
  return { user: userEvent.setup(), onOpen, onSort, sorted };
}

const bodyRows = () => within(screen.getAllByRole('rowgroup')[1]!).getAllByRole('row');

describe('ProblemsTable (SCR-05)', () => {
  it('shows one row per problem in the given order, with calls and place in code', () => {
    const { sorted } = setup();
    const rows = bodyRows();
    expect(rows).toHaveLength(sorted.length);
    sorted.forEach((p, i) => {
      expect(within(rows[i]!).getByRole('link', { name: p.title })).toHaveAttribute(
        'href',
        `/projects/1/problems/${p.id}`,
      );
      expect(rows[i]).toHaveTextContent(formatCount(p.calls));
      expect(rows[i]).toHaveTextContent(p.placeInCode ?? 'No application frame');
    });
  });

  it('marks the sorted column with aria-sort and leaves the other one unsorted', () => {
    setup({ sort: 'calls', order: 'asc' });
    expect(screen.getByRole('columnheader', { name: /Calls/ })).toHaveAttribute('aria-sort', 'ascending');
    expect(screen.getByRole('columnheader', { name: /Share of time/ })).toHaveAttribute('aria-sort', 'none');
  });

  it('asks for a new sort when a sortable header is pressed', async () => {
    const { user, onSort } = setup();
    await user.click(screen.getByRole('button', { name: /Calls/ }));
    expect(onSort).toHaveBeenCalledWith('calls');
    await user.click(screen.getByRole('button', { name: /Share of time/ }));
    expect(onSort).toHaveBeenLastCalledWith('share');
  });

  it('opens a problem when its row is clicked', async () => {
    const { user, onOpen, sorted } = setup();
    await user.click(bodyRows()[1]!.querySelector('td')!);
    expect(onOpen).toHaveBeenCalledWith(sorted[1]!.id);
  });

  it('steps to the next and previous row with the arrow keys and stops at the ends', async () => {
    const { user, onOpen, sorted } = setup();
    const linkOf = (row: number) => within(bodyRows()[row]!).getByRole('link');
    // The table moves the focus in the next animation frame; wait for it as a user would before the next key.
    linkOf(0).focus();
    await user.keyboard('{ArrowDown}');
    expect(onOpen).toHaveBeenLastCalledWith(sorted[1]!.id);
    await waitFor(() => expect(linkOf(1)).toHaveFocus());
    await user.keyboard('{ArrowUp}');
    expect(onOpen).toHaveBeenLastCalledWith(sorted[0]!.id);
    await waitFor(() => expect(linkOf(0)).toHaveFocus());
    await user.keyboard('{ArrowUp}');
    expect(onOpen).toHaveBeenCalledTimes(2);
    linkOf(sorted.length - 1).focus();
    await user.keyboard('{ArrowDown}');
    expect(onOpen).toHaveBeenCalledTimes(2);
    expect(linkOf(sorted.length - 1)).toHaveFocus();
  });

  it('shows the status column only when the list mixes statuses', () => {
    setup({ showStatus: true });
    expect(screen.getByRole('columnheader', { name: 'Status' })).toBeInTheDocument();
  });

  it('marks the selected row and drops the place-in-code column when compact', () => {
    const { sorted } = setup({ compact: true, selectedId: sorted0() });
    expect(screen.queryByRole('columnheader', { name: 'Place in code' })).not.toBeInTheDocument();
    expect(screen.queryByRole('columnheader', { name: 'Status' })).not.toBeInTheDocument();
    const selected = bodyRows().find((r) => r.getAttribute('aria-selected') === 'true');
    expect(selected).toHaveAttribute('data-problem-id', String(sorted[0]!.id));
    expect(within(selected!).getByRole('link')).toHaveAttribute('aria-current', 'true');
  });

  it('puts the other findings of a query under the first one and shows no share that was not measured', () => {
    const [lead, other] = items as [ProblemSummary, ProblemSummary];
    setup({
      rows: [
        { ...lead, shareOfTime: null },
        { ...other, shareOfTime: null, leadProblemId: lead.id },
      ],
    });
    const [first, second] = bodyRows();
    expect(first).toHaveTextContent(lead.endpoint!);
    expect(second).toHaveTextContent('Same cause as above');
    expect(screen.getAllByText('Not measured')).toHaveLength(2);
    expect(screen.queryByText('0%')).toBeNull();
  });
});

function sorted0(): number {
  return applyProblemFilters(items, { ...defaultProblemFilters, status: 'ALL' })[0]!.id;
}
