import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import { server } from '@/mocks/server';
import type { RunQueries } from '@/shared/api';
import { renderApp } from '@/test/render';

const as = 'developer@example.org';
const url = '*/api/v1/projects/:projectId/live/queries';
const pathOf = (endpoint: string) => `/projects/1/live?endpoint=${encodeURIComponent(endpoint)}`;
const OWNER = pathOf('GET /owners/{ownerId}');

const block = () => screen.findByRole('region', { name: 'Queries' });
const rows = async () => within(await block()).findAllByRole('button', { expanded: false });
const names = async () => (await rows()).filter((r) => r.closest('li')).map((r) => r.textContent);

const run = (queries: number, omittedQueries = 0): RunQueries => ({
  runs: 1,
  average: [
    { query: 'select 1', placeInCode: null, shareOfRuns: 1, executions: 1, durationMs: 1, rowsRead: null },
  ],
  omittedQueries: 0,
  latest: [],
  recorded: [
    {
      choice: 'TYPICAL',
      startedAt: '2026-12-28T10:00:00Z',
      durationMs: null,
      omittedQueries,
      queries: Array.from({ length: queries }, (_, i) => ({
        query: `select t.id from t${i} t where t.id = ?`,
        placeInCode: null,
        executions: 1,
        durationMs: 2,
        rowsRead: null,
        bars: [{ startMs: i * 2, endMs: i * 2 + 2 }],
      })),
    },
  ],
});

describe('RunQueries (SCR-15, ADR 0101)', () => {
  it('shows the queries of a typical run in their order, repeated ones as one row', async () => {
    renderApp(OWNER, { as });
    const list = await names();
    expect(list).toHaveLength(4);
    expect(list[0]).toMatch(/^owners by id/);
    expect(list[1]).toMatch(/^pets by owner_id×11/);
    expect(list[3]).toMatch(/^visits by pet_id/);
    const pets = (await rows()).find((r) => r.textContent.startsWith('pets'))!;
    expect(pets.querySelectorAll('[style]')).toHaveLength(11);
  });

  it('opens a query with its SQL, place in the code and rows', async () => {
    const user = userEvent.setup();
    renderApp(OWNER, { as });
    const pets = (await rows()).find((r) => r.textContent.startsWith('pets'))!;
    await user.click(pets);
    expect(pets).toHaveAttribute('aria-expanded', 'true');
    const region = await block();
    expect(within(region).getByText(/^select p\.id, p\.name/)).toBeInTheDocument();
    expect(within(region).getByText('OwnerController.showOwner:171 · 2 rows each')).toBeInTheDocument();
  });

  it('switches to the average, with the queries only some runs execute, and to the slowest run', async () => {
    const user = userEvent.setup();
    renderApp(OWNER, { as });
    await user.click(await screen.findByRole('radio', { name: 'Average' }));
    expect((await names()).at(-1)).toMatch(/^vets by idin 12% of runs/);
    await user.click(screen.getByRole('radio', { name: 'Slowest' }));
    expect(await names()).toHaveLength(5);
    expect(await block()).not.toHaveTextContent('of runs');
  });

  it('names a write of background work', async () => {
    renderApp(pathOf('KAFKA PaymentListener.onPaid').replace('/1/', '/2/'), { as });
    const list = await names();
    expect(list[1]).toMatch(/^insert payments/);
    expect(list[2]).toMatch(/^update orders by id/);
  });

  it('ends the axis with the last query when the run was not measured, and shows long lists in parts', async () => {
    const user = userEvent.setup();
    server.use(http.get(url, () => HttpResponse.json(run(15, 3))));
    renderApp(OWNER, { as });
    expect(await names()).toHaveLength(12);
    const region = await block();
    expect(within(region).getByText('30 ms')).toBeInTheDocument();
    await user.click(within(region).getByRole('button', { name: 'Show all 15 queries' }));
    expect(await names()).toHaveLength(15);
    expect(region).toHaveTextContent('3 more queries not shown');
  });

  it('says when nothing ran, and offers a retry after an error', async () => {
    const user = userEvent.setup();
    let failed = false;
    server.use(
      http.get(url, () => {
        if (failed)
          return HttpResponse.json({ runs: 4, average: [], omittedQueries: 0, latest: [], recorded: [] });
        failed = true;
        return HttpResponse.json({ status: 500, code: 'INTERNAL' }, { status: 500 });
      }),
    );
    renderApp(OWNER, { as });
    await user.click(await within(await block()).findByRole('button', { name: /again|retry/i }));
    expect(await within(await block()).findByText('No queries.')).toBeInTheDocument();
    expect(screen.queryByRole('radio', { name: 'Typical' })).not.toBeInTheDocument();
  });
});
