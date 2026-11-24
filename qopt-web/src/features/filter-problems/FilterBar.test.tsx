import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { defaultProblemFilters, type ProblemFilters } from '@/entities/problem';
import { FilterBar } from './FilterBar';

const endpoints = ['GET /owners', 'GET /vets.html'];

function setup(filters: Partial<ProblemFilters> = {}) {
  const onChange = vi.fn();
  const onClear = vi.fn();
  const user = userEvent.setup();
  const view = render(
    <FilterBar
      filters={{ ...defaultProblemFilters, ...filters }}
      endpoints={endpoints}
      onChange={onChange}
      onClear={onClear}
    />,
  );
  return { user, onChange, onClear, ...view };
}

describe('FilterBar (SCR-05)', () => {
  it('lists "All" and every endpoint of the project', () => {
    setup();
    const options = Array.from(
      screen.getByLabelText<HTMLSelectElement>('Endpoint').options,
      (o) => o.textContent,
    );
    expect(options).toEqual(['All', ...endpoints]);
  });

  it.each([
    ['Endpoint', 'GET /vets.html', { endpoint: 'GET /vets.html' }],
    ['Type', 'FULL_SCAN', { type: 'FULL_SCAN' }],
    ['Status', 'ALL', { status: 'ALL' }],
    ['Period', '7d', { period: '7d' }],
  ])('reports a change of %s as a patch', async (label, value, patch) => {
    const { user, onChange } = setup();
    await user.selectOptions(screen.getByLabelText(label), value);
    expect(onChange).toHaveBeenCalledWith(patch);
  });

  it('sends the search once, after typing stops, not on every key', async () => {
    const { user, onChange } = setup();
    await user.type(screen.getByRole('searchbox', { name: 'Search problems' }), 'visit');
    expect(onChange).not.toHaveBeenCalled();
    await vi.waitFor(() => expect(onChange).toHaveBeenCalledWith({ q: 'visit' }));
    expect(onChange).toHaveBeenCalledTimes(1);
  });

  it('shows the current value of each filter inside its control', () => {
    setup({ type: 'N_PLUS_ONE', period: '30d' });
    expect(screen.getByText('Type:').parentElement).toHaveTextContent('Type: Repeated queries (N+1)');
    expect(screen.getByText('Period:').parentElement).toHaveTextContent('Period: 30 days');
    expect(screen.getByLabelText('Type')).toHaveValue('N_PLUS_ONE');
    expect(screen.getByLabelText('Period')).toHaveValue('30d');
  });

  it('hides "Clear filters" with the default filters and a sort order only', () => {
    setup({ sort: 'calls', order: 'asc' });
    expect(screen.queryByRole('button', { name: 'Clear filters' })).not.toBeInTheDocument();
  });

  it('shows "Clear filters" when a filter or the search is set and calls onClear', async () => {
    const { user, onClear } = setup({ q: 'owners' });
    await user.click(screen.getByRole('button', { name: 'Clear filters' }));
    expect(onClear).toHaveBeenCalledOnce();
  });

  it('takes a new search value from the address (Back, Clear filters)', () => {
    const { rerender, onChange, onClear } = setup({ q: 'visit' });
    expect(screen.getByRole('searchbox')).toHaveValue('visit');
    rerender(
      <FilterBar
        filters={defaultProblemFilters}
        endpoints={endpoints}
        onChange={onChange}
        onClear={onClear}
      />,
    );
    expect(screen.getByRole('searchbox')).toHaveValue('');
  });
});
