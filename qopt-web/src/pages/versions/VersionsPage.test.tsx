import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { server } from '@/mocks/server';
import { VERSIONS } from '@/shared/config/messages';
import { renderApp } from '@/test/render';

const as = 'developer@example.org';
const versionsUrl = '*/api/v1/projects/:projectId/versions';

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

describe('VersionsPage (SCR-19, ADR 0090)', () => {
  const width = window.innerWidth;
  beforeEach(() => resize(1440));
  afterEach(() => resize(width));

  it('compares the two last versions, the slower work first, and does not call it verified', async () => {
    renderApp('/projects/1/versions', { as });
    const table = await screen.findByRole('table', { name: /1\.4\.0 and 1\.5\.0/ });
    const rows = within(table).getAllByRole('row').slice(1);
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
    renderApp('/projects/1/versions', { as });
    await user.selectOptions(await screen.findByRole('combobox', { name: 'Before' }), '1.5.0');
    expect(window.location.search).toContain('before=1.5.0');
  });

  it('says what to do before the first version and with only one', async () => {
    server.use(http.get(versionsUrl, () => HttpResponse.json({ items: [] })));
    const { unmount } = renderApp('/projects/1/versions', { as });
    expect(await screen.findByRole('heading', { name: VERSIONS.EMPTY_TITLE })).toBeInTheDocument();
    unmount();
    server.use(http.get(versionsUrl, () => HttpResponse.json({ items: [run('2.0', 'TESTS')] })));
    renderApp('/projects/1/versions', { as });
    expect(await screen.findByText(VERSIONS.ONE_VERSION('2.0'))).toBeInTheDocument();
  });

  it('reports a failed comparison in place', async () => {
    server.use(
      http.get('*/api/v1/projects/:projectId/version-comparison', () =>
        HttpResponse.json({ code: 'INTERNAL_ERROR' }, { status: 500 }),
      ),
    );
    renderApp('/projects/1/versions', { as });
    expect(
      await screen.findByRole('button', { name: /try again|retry/i }, { timeout: 8000 }),
    ).toBeInTheDocument();
  }, 12_000);

  it('shows cards on a phone', async () => {
    resize(390);
    renderApp('/projects/1/versions', { as });
    const list = await screen.findByRole('list', { name: /1\.4\.0 and 1\.5\.0/ });
    expect(within(list).getAllByRole('listitem')).toHaveLength(4);
    expect(screen.queryByRole('table')).not.toBeInTheDocument();
  });
});
