import { act, renderHook } from '@testing-library/react';
import type { ReactNode } from 'react';
import { MemoryRouter, useLocation } from 'react-router';
import { describe, expect, it } from 'vitest';
import { defaultProblemFilters } from '@/entities/problem';
import { useProblemFilters } from './useProblemFilters';

function setup(initial: string) {
  const wrapper = ({ children }: { children: ReactNode }) => (
    <MemoryRouter initialEntries={[initial]}>{children}</MemoryRouter>
  );
  return renderHook(() => ({ ...useProblemFilters(), location: useLocation() }), { wrapper });
}

describe('useProblemFilters (filters as URL state, 3.2)', () => {
  it('reads the defaults from an address without parameters', () => {
    const { result } = setup('/projects/1/problems');
    expect(result.current.filters).toEqual(defaultProblemFilters);
    expect(result.current.search).toBe('');
  });

  it('reads valid parameters and falls back to the default for unknown values', () => {
    const { result } = setup('/p?type=FULL_SCAN&status=bogus&period=7d&sort=calls&order=asc&q=owner');
    expect(result.current.filters).toEqual({
      ...defaultProblemFilters,
      type: 'FULL_SCAN',
      period: '7d',
      sort: 'calls',
      order: 'asc',
      q: 'owner',
    });
  });

  it('writes a change to the address, keeps the other parameters and leaves defaults out', () => {
    const { result } = setup('/p?type=FULL_SCAN');
    act(() => result.current.update({ endpoint: ['GET /owners'] }));
    const params = new URLSearchParams(result.current.location.search);
    expect(params.get('type')).toBe('FULL_SCAN');
    expect(params.get('endpoint')).toBe('GET /owners');
    act(() => result.current.update({ type: 'ALL' }));
    expect(new URLSearchParams(result.current.location.search).has('type')).toBe(false);
    expect(result.current.filters.endpoint).toEqual(['GET /owners']);
  });

  it('clears the filters and the search but keeps the sort order', () => {
    const { result } = setup('/p?type=FULL_SCAN&q=x&status=ALL&sort=calls&order=asc');
    act(() => result.current.clear());
    expect(result.current.filters).toEqual({ ...defaultProblemFilters, sort: 'calls', order: 'asc' });
    expect(result.current.search).toBe('sort=calls&order=asc');
  });
});
