import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { analyticsOf } from '@/mocks/analytics';
import { db } from '@/mocks/db';
import { server } from '@/mocks/server';
import { L } from '@/shared/config/messages';
import { renderApp } from '@/test/render';

const as = 'developer@example.org';
const analyticsUrl = '*/api/v1/projects/:projectId/live/analytics';

function resize(width: number) {
  Object.defineProperty(window, 'innerWidth', { configurable: true, value: width });
}

const table = () => screen.findByRole('table', { name: /Endpoints/ });
const rowNames = async () =>
  within(await table())
    .getAllByRole('rowheader')
    .map((h) => h.textContent);
const rowOf = async (name: string | RegExp) =>
  within(await table())
    .getByRole('rowheader', { name })
    .closest('tr')!;

describe('LivePage (SCR-15, ADR 0076)', () => {
  const width = window.innerWidth;
  beforeEach(() => resize(1440));
  afterEach(() => resize(width));

  it('shows the average response of all time, its database share, the slowest and the fastest endpoint', async () => {
    renderApp('/projects/1/live', { as });
    expect(await screen.findByRole('heading', { level: 1, name: 'Live' })).toBeInTheDocument();
    const average = await screen.findByRole('region', { name: 'Average response' });
    expect(average).toHaveTextContent('290 ms');
    expect(average).toHaveTextContent('84% in the database');
    expect(screen.getByText('Spring PetClinic · All time · 82,280 requests')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: /^Slowest/ })).toHaveTextContent('412 msGET /owners86%');
    expect(screen.getByRole('link', { name: /^Fastest/ })).toHaveTextContent('4 msGET /oups0%');
  });

  it('draws the p95 over time and names it for every step', async () => {
    renderApp('/projects/1/live?period=5m', { as });
    const chart = await screen.findByRole('img', { name: /^Average response over the period.* and p95$/ });
    const steps = [...chart.querySelectorAll('title')].map((t) => t.textContent);
    expect(steps.length).toBeGreaterThan(1);
    for (const step of steps) expect(step).toMatch(/\np95 [\d.,]+ ms$/);
    expect(screen.getByRole('region', { name: 'Average response' })).toHaveTextContent('p95');
  });

  it('lists the endpoints, the slowest first, and sorts by another column and direction', async () => {
    const user = userEvent.setup();
    renderApp('/projects/1/live', { as });
    expect((await rowNames()).slice(0, 3)).toEqual([
      'GET /owners',
      'GET /owners/{ownerId}',
      'GET /vets.html',
    ]);
    await user.click(screen.getByRole('button', { name: /^Average response/ }));
    expect((await rowNames())[0]).toBe('GET /oups');
    await user.click(screen.getByRole('button', { name: /^Requests/ }));
    expect((await rowNames()).at(-1)).toBe('GET /oups');
    expect(window.location.search).toBe('?sort=requests');
  });

  it('finds endpoints by name', async () => {
    const user = userEvent.setup();
    renderApp('/projects/1/live', { as });
    await table();
    await user.type(screen.getByRole('searchbox', { name: 'Search endpoints' }), 'vets');
    expect(await rowNames()).toEqual(['GET /vets.html']);
    await user.type(screen.getByRole('searchbox', { name: 'Search endpoints' }), 'x');
    expect(screen.getByText(L.NO_MATCH)).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Clear search' }));
    expect(await rowNames()).toHaveLength(6);
  });

  it('filters by period and source and keeps both in the address', async () => {
    const user = userEvent.setup();
    renderApp('/projects/1/live', { as });
    await table();
    await user.click(screen.getByRole('radio', { name: '24 h' }));
    expect(await screen.findByText('Spring PetClinic · 24 h · 3,143 requests')).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText(/Source/), { target: { value: 'TESTS' } });
    expect(await screen.findByText('Spring PetClinic · 24 h · 440 requests')).toBeInTheDocument();
    expect(window.location.search).toBe('?period=24h&source=TESTS');
  });

  it('links one finding directly, several problems to the filtered list, several suggestions to the details', async () => {
    renderApp('/projects/1/live', { as });
    const vets = within(await rowOf('GET /vets.html'));
    expect(vets.getByRole('link', { name: '1 problem' })).toHaveAttribute('href', '/projects/1/problems/104');
    expect(vets.getByRole('link', { name: '1 suggestion' })).toHaveAttribute(
      'href',
      expect.stringMatching(/^\/projects\/1\/(problems|verifications)\/\d+$/),
    );
    const owners = within(await rowOf('GET /owners'));
    expect(owners.getByRole('link', { name: '3 problems' })).toHaveAttribute(
      'href',
      '/projects/1/problems?endpoint=GET+%2Fowners&period=30d',
    );
    expect(owners.getByRole('link', { name: '3 suggestions' })).toHaveAttribute(
      'href',
      '/projects/1/live?endpoint=GET+%2Fowners',
    );
    expect(within(await rowOf('GET /oups')).getByText('None')).toBeInTheDocument();
  });

  it('opens an endpoint beside the list and closes it with Escape, the focus back in the list', async () => {
    const user = userEvent.setup();
    renderApp('/projects/1/live', { as });
    await user.click(within(await rowOf('GET /owners')).getByText('48,210'));
    const pane = await screen.findByRole('complementary', { name: 'Endpoint details' });
    expect(within(pane).getByRole('heading', { name: 'GET /owners' })).toHaveFocus();
    expect(pane).toHaveTextContent('Fastest38 msAverage412 msp95690 msSlowest2,140 ms');
    expect(pane).toHaveTextContent('Database 356 ms, 21 queriesApplication 56 ms');
    expect(
      await within(pane).findByRole('img', {
        name: 'Average response and p95 of this endpoint over the period',
      }),
    ).toBeInTheDocument();
    expect(within(within(pane).getByRole('region', { name: 'Problems' })).getAllByRole('link')).toHaveLength(
      3,
    );
    const fixes = within(pane).getByRole('region', { name: 'Suggestions' });
    expect(within(fixes).getByRole('link', { name: /Load visits in batches/ })).toHaveTextContent('4.6×');
    expect(await table()).toBeInTheDocument();

    await user.keyboard('{Escape}');
    expect(screen.queryByRole('complementary', { name: 'Endpoint details' })).not.toBeInTheDocument();
    await waitFor(() => expect(screen.getByRole('link', { name: 'GET /owners' })).toHaveFocus());
  });

  it('shows the database time alone for a collector that does not measure the response', async () => {
    server.use(
      http.get(analyticsUrl, () => {
        const measured = analyticsOf(db.projects[1]!, 'all', 'ALL', 'HTTP', null);
        const none = { meanResponseMs: null, p95ResponseMs: null, minResponseMs: null, maxResponseMs: null };
        return HttpResponse.json({
          ...measured,
          measuredRequests: 0,
          meanResponseMs: null,
          series: measured.series.map((p) => ({ ...p, meanResponseMs: null })),
          endpoints: measured.endpoints.map((e) => ({ ...e, ...none, measuredRequests: 0 })),
        });
      }),
    );
    renderApp('/projects/2/live', { as });
    const average = await screen.findByRole('region', { name: 'Average DB time' });
    expect(average).not.toHaveTextContent('in the database');
    expect(within(await rowOf('GET /visits')).getByText('DB')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Check' })).toHaveAttribute(
      'href',
      '/projects/2/settings/connection',
    );
  });

  it('filters background work by its kind and marks what is new or got slower (ADR 0086)', async () => {
    const user = userEvent.setup();
    renderApp('/projects/2/live', { as });
    await table();
    expect(screen.getByText('98% of queries named')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /^Runs/ })).toBeInTheDocument();
    expect(
      within(await rowOf(/^JOB VisitReminderJob\.send/)).getByText('SQL 2.4× longer'),
    ).toBeInTheDocument();
    expect(within(await rowOf(/^KAFKA PaymentListener/)).getByText('New')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: /^Total SQL/ }));
    expect((await rowNames())[0]).toBe('GET /visits');

    fireEvent.change(screen.getByLabelText(/Work/), { target: { value: 'JOB' } });
    await waitFor(async () => expect(await rowNames()).toEqual(['JOB VisitReminderJob.sendSQL 2.4× longer']));
    expect(screen.getByText(/· 48 runs$/)).toBeInTheDocument();
    expect(window.location.search).toBe('?kind=JOB&sort=database');
  });

  it('shows no kind filter without background work', async () => {
    renderApp('/projects/1/live', { as });
    await table();
    expect(screen.queryByLabelText(/Work/)).not.toBeInTheDocument();
    expect(within(await rowOf('GET /owners')).getByText('4.8 h')).toBeInTheDocument();
  });

  it('leads to the connection settings before the first request', async () => {
    renderApp('/projects/3/live', { as });
    expect(await screen.findByRole('heading', { name: L.EMPTY_TITLE })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Connect' })).toHaveAttribute(
      'href',
      '/projects/3/settings/connection',
    );
    expect(screen.queryByRole('radio', { name: 'All time' })).not.toBeInTheDocument();
  });

  it('offers a retry when the request times cannot be read', async () => {
    const user = userEvent.setup();
    server.use(http.get(analyticsUrl, () => HttpResponse.json({}, { status: 500 }), { once: true }));
    renderApp('/projects/1/live', { as });
    await user.click(await screen.findByRole('button', { name: /Try again|Retry/ }));
    expect(await table()).toBeInTheDocument();
  });

  it('on a phone lists the endpoints as blocks and opens one in place of the list', async () => {
    resize(390);
    const user = userEvent.setup();
    renderApp('/projects/1/live', { as });
    const list = await screen.findByRole('list', { name: 'Endpoints' });
    expect(screen.queryByRole('table')).not.toBeInTheDocument();
    expect(screen.queryByRole('searchbox')).not.toBeInTheDocument();
    await user.click(within(list).getByRole('link', { name: /^GET \/vets\.html/ }));
    expect(await screen.findByRole('heading', { level: 1, name: 'GET /vets.html' })).toBeInTheDocument();
    expect(screen.queryByRole('list', { name: 'Endpoints' })).not.toBeInTheDocument();
    await user.click(within(screen.getByRole('main')).getByRole('link', { name: 'Live' }));
    expect(await screen.findByRole('list', { name: 'Endpoints' })).toBeInTheDocument();
  });
});
