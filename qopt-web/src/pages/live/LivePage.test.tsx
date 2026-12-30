import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { analyticsOf } from '@/mocks/analytics';
import { db } from '@/mocks/db';
import { queryStatisticsOf } from '@/mocks/query-statistics';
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

const statisticsUrl = '*/api/v1/projects/:projectId/live/query-statistics';
const queries = async () =>
  within(await screen.findByRole('list', { name: 'Queries' })).getAllByRole('listitem');

describe('LivePage, queries (SCR-15, ADR 0112)', () => {
  const width = window.innerWidth;
  beforeEach(() => resize(1440));
  afterEach(() => resize(width));

  it('shows the figures of the period, a dot per query and the queries with the most time', async () => {
    renderApp('/projects/1/live', { as });
    const now = await screen.findByRole('region', { name: 'Queries now' });
    expect(now).toHaveTextContent(/Queries.*Average.*ms.*In the database.*Failed queries/);
    expect(now).not.toHaveTextContent('Failed requests');
    expect(within(now).getByRole('img', { name: /queries of one minute/ })).toBeInTheDocument();
    expect(now.querySelectorAll('i').length).toBeGreaterThan(100);
    expect(now).toHaveTextContent('1 min ago');
    expect((await queries())[0]).toHaveTextContent('GET /owners');
  });

  it('one press on a type leaves only its dots, figures and queries', async () => {
    const user = userEvent.setup();
    renderApp('/projects/2/live', { as });
    const all = (await screen.findByRole('region', { name: 'Queries now' })).querySelectorAll('i').length;
    await user.click(screen.getByRole('radio', { name: 'Kafka' }));
    const now = await screen.findByRole('region', { name: 'Kafka queries now' });
    expect(now.querySelectorAll('i').length).toBeLessThanOrEqual(all);
    await waitFor(async () => {
      for (const q of await queries()) expect(q).toHaveTextContent('KAFKA PaymentListener.onPaid');
    });
    expect(window.location.search).toBe('?origin=KAFKA');
    await user.click(screen.getByRole('radio', { name: 'All' }));
    await waitFor(async () => expect((await queries()).length).toBeGreaterThan(3));
    expect(window.location.search).toBe('');
  });

  it('a type shows how its runs ended and, for Kafka, the unread messages of each topic (ADR 0113)', async () => {
    const user = userEvent.setup();
    renderApp('/projects/2/live', { as });
    await user.click(await screen.findByRole('radio', { name: 'Kafka' }));
    const kafka = await screen.findByRole('region', { name: 'Kafka queries now' });
    expect(kafka).toHaveTextContent(/Failed messages.*Unread messages128/);
    expect(kafka).not.toHaveTextContent('Retries');
    await user.click(within(kafka).getByRole('button', { name: 'Unread messages by topic' }));
    expect(within(kafka).getByRole('note')).toHaveTextContent('visits.created 128');
    await user.click(screen.getByRole('radio', { name: 'Temporal' }));
    const temporal = await screen.findByRole('region', { name: 'Temporal queries now' });
    expect(temporal).toHaveTextContent(/Failed activities.*Retries.*Wait in queue.*ms/);
    expect(temporal).not.toHaveTextContent('Unread messages');
  });

  it('an application that does not report outcomes shows no figures about them', async () => {
    server.use(
      http.get(statisticsUrl, () =>
        HttpResponse.json({
          ...queryStatisticsOf(
            db.projects.find((p) => p.id === 2)!,
            '24h',
            'ALL',
            {
              origin: 'KAFKA',
              endpoint: null,
              sort: 'TIME',
            },
          ),
          runs: [],
          queues: [],
        }),
      ),
    );
    renderApp('/projects/2/live?origin=KAFKA', { as });
    const now = await screen.findByRole('region', { name: 'Kafka queries now' });
    expect(now).toHaveTextContent('Failed queries');
    expect(now).not.toHaveTextContent(/Failed messages|Unread/);
  });

  it('opens a query with its whole SQL, its place and links to the problem and the endpoint', async () => {
    const user = userEvent.setup();
    renderApp('/projects/1/live', { as });
    await screen.findByRole('list', { name: 'Queries' });
    const row = (await queries()).find((q) => /GET \/vets\.html Repeated/.test(q.textContent))!;
    await user.click(within(row).getByRole('button', { expanded: false }));
    expect(within(row).getByRole('button', { name: 'Copy SQL' })).toBeInTheDocument();
    expect(row).toHaveTextContent('Vet.getSpecialties:58');
    expect(row).toHaveTextContent(/Slowest[\d.,]+ ms/);
    expect(
      within(row)
        .getAllByRole('link')
        .map((a) => a.getAttribute('href')),
    ).toEqual(['/projects/1/problems/104', '/projects/1/live?view=endpoints&endpoint=GET+%2Fvets.html']);
  });

  it('sorts the queries and keeps the order in the address', async () => {
    renderApp('/projects/1/live', { as });
    await queries();
    fireEvent.change(screen.getByLabelText('Order'), { target: { value: 'FREQUENT' } });
    await waitFor(async () => expect((await queries())[0]).toHaveTextContent(/ each/));
    expect(window.location.search).toBe('?by=FREQUENT');
  });

  it('says when the last queries ran instead of "now"', async () => {
    renderApp('/projects/2/live', { as });
    const now = await screen.findByRole('region', { name: 'Queries now' });
    expect(now).toHaveTextContent(/\d\d:\d\d:\d\d/);
    expect(now).not.toHaveTextContent('1 min ago');
  });

  it('offers a retry when the queries cannot be read', async () => {
    const user = userEvent.setup();
    server.use(http.get(statisticsUrl, () => HttpResponse.json({}, { status: 500 }), { once: true }));
    renderApp('/projects/1/live', { as });
    await user.click(await screen.findByRole('button', { name: /Try again|Retry/ }));
    expect(await queries()).not.toHaveLength(0);
  });
});

describe('LivePage, endpoints (SCR-15, ADR 0076)', () => {
  const width = window.innerWidth;
  beforeEach(() => resize(1440));
  afterEach(() => resize(width));

  it('lists the endpoints, the slowest first, and sorts by another column and direction', async () => {
    const user = userEvent.setup();
    renderApp('/projects/1/live?view=endpoints', { as });
    expect((await rowNames()).slice(0, 3)).toEqual([
      'GET /owners',
      'GET /owners/{ownerId}',
      'GET /vets.html',
    ]);
    await user.click(screen.getByRole('button', { name: /^Average response/ }));
    expect((await rowNames())[0]).toBe('GET /oups');
    await user.click(screen.getByRole('button', { name: /^Requests/ }));
    expect((await rowNames()).at(-1)).toBe('GET /oups');
    expect(window.location.search).toBe('?view=endpoints&sort=requests');
  });

  it('finds endpoints by name', async () => {
    const user = userEvent.setup();
    renderApp('/projects/1/live?view=endpoints', { as });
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
    renderApp('/projects/1/live?view=endpoints', { as });
    await table();
    await user.click(screen.getByRole('radio', { name: '24 h' }));
    expect(await screen.findByRole('radio', { name: '24 h' })).toBeChecked();
    fireEvent.change(screen.getByLabelText(/Source/), { target: { value: 'TESTS' } });
    expect(window.location.search).toBe('?period=24h&source=TESTS&view=endpoints');
    expect(await table()).toBeInTheDocument();
  });

  it('links one finding directly, several problems to the filtered list', async () => {
    renderApp('/projects/1/live?view=endpoints', { as });
    const vets = within(await rowOf('GET /vets.html'));
    expect(vets.getByRole('link', { name: '1 problem' })).toHaveAttribute('href', '/projects/1/problems/104');
    const owners = within(await rowOf('GET /owners'));
    expect(owners.getByRole('link', { name: '3 problems' })).toHaveAttribute(
      'href',
      '/projects/1/problems?endpoint=GET+%2Fowners&period=30d',
    );
    expect(within(await rowOf('GET /oups')).getByText('None')).toBeInTheDocument();
  });

  it('opens an endpoint beside the list and closes it with Escape, the focus back in the list', async () => {
    const user = userEvent.setup();
    renderApp('/projects/1/live?view=endpoints', { as });
    await user.click(within(await rowOf('GET /owners')).getByText('48,210'));
    const pane = await screen.findByRole('complementary', { name: 'Endpoint details' });
    expect(within(pane).getByRole('heading', { name: 'GET /owners' })).toHaveFocus();
    expect(pane).toHaveTextContent('Fastest38 msAverage412 msp95690 msSlowest2,140 ms');
    expect(pane).toHaveTextContent('412 ms per requestMost of the time goes to SQL.');
    expect(pane).toHaveTextContent('Queries21 · 356 ms');
    expect(
      await within(pane).findByRole('img', {
        name: 'Average response and p95 of this endpoint over the period',
      }),
    ).toBeInTheDocument();
    expect(within(within(pane).getByRole('region', { name: 'Problems' })).getAllByRole('link')).toHaveLength(
      3,
    );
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
    renderApp('/projects/2/live?view=endpoints', { as });
    expect(within(await rowOf('GET /visits')).getByText('DB')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Check' })).toHaveAttribute(
      'href',
      '/projects/2/settings/connection',
    );
  });

  it('filters background work by what runs it and marks what is new or got slower (ADR 0086)', async () => {
    const user = userEvent.setup();
    renderApp('/projects/2/live?view=endpoints', { as });
    await table();
    expect(screen.getByRole('button', { name: /^Runs/ })).toBeInTheDocument();
    expect(
      within(await rowOf(/^JOB VisitReminderJob\.send/)).getByText('SQL 2.4× longer'),
    ).toBeInTheDocument();
    expect(within(await rowOf(/^KAFKA PaymentListener/)).getByText('New')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: /^Total SQL/ }));
    expect((await rowNames())[0]).toBe('GET /visits');

    await user.click(screen.getByRole('radio', { name: 'Jobs' }));
    await waitFor(async () => expect(await rowNames()).toEqual(['JOB VisitReminderJob.sendSQL 2.4× longer']));
    expect(window.location.search).toBe('?origin=JOB&view=endpoints&sort=database');
  });

  it('offers only what runs queries', async () => {
    renderApp('/projects/1/live?view=endpoints', { as });
    await table();
    expect(within(screen.getByRole('group', { name: 'Type' })).getAllByRole('radio')).toHaveLength(2);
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
    renderApp('/projects/1/live?view=endpoints', { as });
    await user.click(await screen.findByRole('button', { name: /Try again|Retry/ }));
    expect(await table()).toBeInTheDocument();
  });

  it('on a phone lists the endpoints as blocks and opens one in place of the list', async () => {
    resize(390);
    const user = userEvent.setup();
    renderApp('/projects/1/live?view=endpoints', { as });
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
