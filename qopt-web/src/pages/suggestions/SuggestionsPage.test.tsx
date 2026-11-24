import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import { db } from '@/mocks/db';
import { server } from '@/mocks/server';
import { E, ERR } from '@/shared/config/messages';
import { renderApp } from '@/test/render';

const listUrl = '*/api/v1/projects/:projectId/suggestions';

async function rows() {
  const table = await screen.findByRole('table', { name: 'Suggestions' });
  return within(table).getAllByRole('row').slice(1);
}

describe('SuggestionsPage (SCR-10, SC3.1)', () => {
  it('lists every suggestion of the project', async () => {
    renderApp('/projects/1/suggestions', { as: 'tech.lead@example.org' });
    expect(await rows()).toHaveLength(db.suggestions.filter((s) => s.projectId === 1).length);
  });

  it('filters by status "Tested" through the address, the queue of decisions', async () => {
    const user = userEvent.setup();
    renderApp('/projects/1/suggestions', { as: 'tech.lead@example.org' });
    await rows();
    await user.selectOptions(screen.getByLabelText('Status'), 'VERIFIED');
    expect(new URLSearchParams(window.location.search).get('status')).toBe('VERIFIED');
    const titles = (await rows()).map((r) => within(r).getByRole('link').textContent);
    expect(titles).toEqual(
      db.suggestions.filter((s) => s.projectId === 1 && s.status === 'VERIFIED').map((s) => s.title),
    );
  });

  it('combines kind and verdict filters and clears them', async () => {
    const user = userEvent.setup();
    renderApp('/projects/1/suggestions?kind=CREATE_INDEX&verdict=IMPROVES', { as: 'tech.lead@example.org' });
    expect(await screen.findByText('No suggestions match these filters.')).toBeInTheDocument();
    const clear = screen.getAllByRole('button', { name: 'Clear filters' });
    await user.click(clear[clear.length - 1]!);
    await waitFor(() => expect(window.location.search).toBe(''));
    expect((await rows()).length).toBeGreaterThan(1);
  });

  it('removes one filter when it is set back to "All"', async () => {
    const user = userEvent.setup();
    renderApp('/projects/1/suggestions?kind=CREATE_INDEX', { as: 'tech.lead@example.org' });
    await rows();
    await user.selectOptions(screen.getByLabelText('Kind'), '');
    expect(window.location.search).toBe('');
  });

  it('opens the result of a tested suggestion and the problem of an untested one', async () => {
    const user = userEvent.setup();
    renderApp('/projects/1/suggestions', { as: 'tech.lead@example.org' });
    expect(await screen.findByRole('link', { name: 'Load visits in batches' })).toHaveAttribute(
      'href',
      '/projects/1/verifications/301',
    );
    expect(screen.getByRole('link', { name: 'Add an index on visits.pet_id' })).toHaveAttribute(
      'href',
      '/projects/1/problems/105',
    );
    const row = screen.getByRole('link', { name: 'Load visits in batches' }).closest('tr')!;
    await user.click(within(row).getByText('Visits loaded one pet at a time'));
    expect(await screen.findByRole('heading', { level: 1, name: 'Verification result' })).toBeInTheDocument();
  });

  it('shows the speedup and "Not tested" in the right columns', async () => {
    renderApp('/projects/1/suggestions', { as: 'tech.lead@example.org' });
    const tested = (await screen.findByRole('link', { name: 'Load visits in batches' })).closest('tr')!;
    expect(tested).toHaveTextContent('4.6x');
    const untested = screen.getByRole('link', { name: 'Add an index on visits.pet_id' }).closest('tr')!;
    expect(untested).toHaveTextContent('Not tested');
  });

  it('shows E-06 for a project without suggestions', async () => {
    renderApp('/projects/3/suggestions', { as: 'tech.lead@example.org' });
    expect(await screen.findByText(E.E06)).toBeInTheDocument();
  });

  it('shows ERR-11 with "Try again" when the list cannot be loaded', async () => {
    server.use(
      http.get(listUrl, () => HttpResponse.json({ status: 500, code: 'INTERNAL' }, { status: 500 })),
    );
    const user = userEvent.setup();
    renderApp('/projects/1/suggestions', { as: 'tech.lead@example.org' });
    expect(await screen.findByText(ERR.ERR11('suggestions'))).toBeInTheDocument();
    server.resetHandlers();
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    expect((await rows()).length).toBeGreaterThan(0);
  });
});
