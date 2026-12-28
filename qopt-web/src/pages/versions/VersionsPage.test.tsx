import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { server } from '@/mocks/server';
import { VERSIONS } from '@/shared/config/messages';
import { renderApp } from '@/test/render';

const as = 'developer@example.org';
const versionsUrl = '*/api/v1/projects/:projectId/versions';
const testsUrl = '*/api/v1/projects/:projectId/version-tests';
const twoTestRuns = '/projects/1/versions?source=TESTS';

function resize(width: number) {
  Object.defineProperty(window, 'innerWidth', { configurable: true, value: width });
}

const run = (version: string, source: 'TESTS' | 'APPLICATION') => ({
  version,
  source,
  runs: 40,
  firstRunAt: '2026-11-26T09:00:00Z',
  lastRunAt: '2026-11-26T09:10:00Z',
});

/** The rows of both groups: "Look at these first", then "Nothing to do". */
const workRows = async () =>
  (await screen.findAllByRole('table', { name: /1\.4\.0 and 1\.5\.0/ })).flatMap((table) =>
    within(table).getAllByRole('row').slice(1),
  );

describe('VersionsPage (SCR-21, ADR 0090)', () => {
  const width = window.innerWidth;
  beforeEach(() => resize(1440));
  afterEach(() => resize(width));

  it('shows the test under equal conditions first, with its result, queries and gaps', async () => {
    const user = userEvent.setup();
    renderApp('/projects/1/versions', { as });
    const rows = await workRows();
    expect(rows).toHaveLength(4);
    expect(screen.getByRole('heading', { name: 'Look at these first: 2' })).toBeInTheDocument();
    // faster, but it answers something else
    expect(rows[0]).toHaveTextContent('Different result');
    expect(rows[0]).toHaveTextContent('Field: response types[].name');
    expect(rows[0]).not.toHaveTextContent('Faster');
    expect(rows[1]).toHaveTextContent('Slower');
    expect(rows[1]).toHaveTextContent('Same');
    await user.click(within(rows[1]!).getByText('Changed queries: 1'));
    expect(within(rows[1]!).getByText(/^select v\.id/)).toBeVisible();
    expect(rows[1]).toHaveTextContent('Per run: 1, then 10');
    expect(screen.getByRole('heading', { name: 'Do not release yet' })).toBeInTheDocument();
    expect(
      screen.getByText('1 with a different result, 1 slower, 1 faster, 1 without a difference'),
    ).toBeInTheDocument();
    expect(screen.getByText('Verified in a test')).toBeInTheDocument();
    const gaps = screen.getByRole('region', { name: 'Not tested: 2' });
    expect(within(gaps).getAllByRole('listitem')[0]).toHaveTextContent('VisitListener.onVisitKafka listener');
  });

  it('switches to the runs of the tests and keeps that in the address', async () => {
    const user = userEvent.setup();
    renderApp('/projects/1/versions', { as });
    await user.selectOptions(await screen.findByRole('combobox', { name: 'Runs' }), 'Tests');
    expect(await screen.findByText('Two test runs')).toBeInTheDocument();
    expect(window.location.search).toContain('source=TESTS');
    expect(screen.queryByText('Verified in a test')).not.toBeInTheDocument();
    expect(screen.queryByRole('columnheader', { name: 'Result' })).not.toBeInTheDocument();
  });

  it('compares the two last versions, the slower work first, and does not call it verified', async () => {
    renderApp(twoTestRuns, { as });
    const rows = await workRows();
    expect(rows).toHaveLength(4);
    expect(rows[0]).toHaveTextContent('GET /owners/{ownerId}');
    expect(rows[0]).toHaveTextContent('Slower');
    expect(rows[0]).toHaveTextContent('Queries per run: 5, then 14');
    expect(rows[3]).toHaveTextContent('Too few runs');
    expect(screen.getByRole('heading', { name: '1 of 4 is slower' })).toBeInTheDocument();
    expect(screen.getByText('Two test runs')).toBeInTheDocument();
    expect(screen.queryByText(/verified/i)).not.toBeInTheDocument();
    expect(screen.getByRole('link', { name: /^Versions/ })).toHaveAttribute('aria-current', 'page');
  });

  it('keeps the chosen version in the address', async () => {
    const user = userEvent.setup();
    renderApp(twoTestRuns, { as });
    await user.selectOptions(await screen.findByRole('combobox', { name: 'Before' }), '1.5.0');
    expect(window.location.search).toContain('before=1.5.0');
  });

  it('says what to do before the first version and with only one', async () => {
    server.use(http.get(testsUrl, () => HttpResponse.json({ items: [] })));
    server.use(http.get(versionsUrl, () => HttpResponse.json({ items: [] })));
    const { unmount } = renderApp(twoTestRuns, { as });
    expect(await screen.findByRole('heading', { name: VERSIONS.EMPTY_TITLE })).toBeInTheDocument();
    unmount();
    server.use(http.get(versionsUrl, () => HttpResponse.json({ items: [run('2.0', 'TESTS')] })));
    renderApp(twoTestRuns, { as });
    expect(await screen.findByText(VERSIONS.ONE_VERSION('2.0'))).toBeInTheDocument();
  });

  it('reports a failed comparison in place', async () => {
    server.use(
      http.get('*/api/v1/projects/:projectId/version-comparison', () =>
        HttpResponse.json({ code: 'INTERNAL_ERROR' }, { status: 500 }),
      ),
    );
    renderApp(twoTestRuns, { as });
    expect(
      await screen.findByRole('button', { name: /try again|retry/i }, { timeout: 8000 }),
    ).toBeInTheDocument();
  }, 12_000);

  it('shows cards on a phone', async () => {
    resize(390);
    renderApp(twoTestRuns, { as });
    const list = await screen.findByRole('list', { name: /1\.4\.0 and 1\.5\.0/ });
    expect(within(list).getAllByRole('listitem')).toHaveLength(4);
    expect(screen.queryByRole('table')).not.toBeInTheDocument();
  });
});
