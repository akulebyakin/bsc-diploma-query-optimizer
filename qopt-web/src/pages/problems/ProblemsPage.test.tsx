import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { delay, http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import { db } from '@/mocks/db';
import { server } from '@/mocks/server';
import { E, ERR, I } from '@/shared/config/messages';
import type { AssistantInfo, MessageExchange } from '@/shared/api/types';
import { renderApp } from '@/test/render';

const problemsUrl = '*/api/v1/projects/:projectId/problems';
const DAY_MS = 24 * 60 * 60 * 1000;

/** Titles the page should list for project 1 in the last 24 hours, computed from the mock data. */
function expectedTitles(
  keep: (p: (typeof db.problems)[number]) => boolean,
  by: 'shareOfTime' | 'calls' = 'shareOfTime',
  dir = -1,
) {
  return db.problems
    .filter((p) => p.projectId === 1 && Date.now() - new Date(p.lastDetectedAt).getTime() <= DAY_MS)
    .filter(keep)
    .sort(
      (a, b) =>
        dir * ((a[by] ?? 0) - (b[by] ?? 0)) ||
        dir * ((a.shareOfTime ?? 0) - (b.shareOfTime ?? 0)) ||
        a.id - b.id,
    )
    .map((p) => p.title);
}

async function listedTitles() {
  const table = await screen.findByRole('table', { name: /Problems/ });
  return within(table)
    .getAllByRole('row')
    .slice(1)
    .map((r) => within(r).getByRole('link').textContent);
}

describe('ProblemsPage (SCR-05, SC2.1)', () => {
  it('lists the open problems of the last 24 hours, most expensive first', async () => {
    renderApp('/projects/1/problems', { as: 'developer@example.org' });
    expect(await screen.findByRole('heading', { level: 1, name: 'Problems' })).toBeInTheDocument();
    expect(await listedTitles()).toEqual(expectedTitles((p) => p.status === 'OPEN'));
  });

  it('switches status with the segments, which count the problems of each status', async () => {
    const user = userEvent.setup();
    renderApp('/projects/1/problems', { as: 'developer@example.org' });
    const status = await screen.findByRole('group', { name: 'Status' });
    const open = expectedTitles((p) => p.status === 'OPEN');
    const all = expectedTitles(() => true);
    expect(await within(status).findByRole('radio', { name: `Open ${open.length}` })).toBeChecked();
    expect(screen.queryByRole('columnheader', { name: 'Status' })).not.toBeInTheDocument();
    await user.click(within(status).getByRole('radio', { name: `All ${all.length}` }));
    expect(await listedTitles()).toEqual(all);
    expect(screen.getByRole('columnheader', { name: 'Status' })).toBeInTheDocument();
  });

  it('filters by type and endpoint through the address', async () => {
    const user = userEvent.setup();
    renderApp('/projects/1/problems', { as: 'developer@example.org' });
    await listedTitles();
    await user.click(screen.getByRole('button', { name: 'Filters' }));
    await user.selectOptions(screen.getByLabelText('Type'), 'FULL_SCAN');
    expect(new URLSearchParams(window.location.search).get('type')).toBe('FULL_SCAN');
    expect(await listedTitles()).toEqual(
      expectedTitles((p) => p.status === 'OPEN' && p.type === 'FULL_SCAN'),
    );

    await user.selectOptions(await screen.findByLabelText('Endpoint'), 'GET /owners');
    expect(await listedTitles()).toEqual(
      expectedTitles((p) => p.status === 'OPEN' && p.type === 'FULL_SCAN' && p.endpoint === 'GET /owners'),
    );
  });

  it('reads the filters of a shared link and shows problems not found in the latest analysis', async () => {
    renderApp('/projects/1/problems?status=NOT_DETECTED&period=30d', { as: 'developer@example.org' });
    const table = await screen.findByRole('table', { name: /Problems/ });
    expect(within(table).getByRole('link', { name: 'Search without an index: types' })).toBeInTheDocument();
    expect(within(table).getAllByRole('row')).toHaveLength(2);
  });

  it('searches in titles and places in code', async () => {
    const user = userEvent.setup();
    renderApp('/projects/1/problems', { as: 'developer@example.org' });
    await listedTitles();
    await user.type(screen.getByRole('searchbox', { name: 'Search problems' }), 'Repository');
    await waitFor(() => expect(new URLSearchParams(window.location.search).get('q')).toBe('Repository'));
    const q = 'repository';
    const expected = expectedTitles(
      (p) =>
        p.status === 'OPEN' &&
        [p.title, p.summary, p.placeInCode ?? ''].some((t) => t.toLowerCase().includes(q)),
    );
    // the address changes before the filtered list renders; wait for the list itself
    await waitFor(async () => expect(await listedTitles()).toEqual(expected));
  });

  it('sorts by calls, then reverses the order on a second press', async () => {
    const user = userEvent.setup();
    renderApp('/projects/1/problems', { as: 'developer@example.org' });
    await listedTitles();
    await user.click(screen.getByRole('button', { name: /Calls/ }));
    expect(await listedTitles()).toEqual(expectedTitles((p) => p.status === 'OPEN', 'calls', -1));
    await user.click(screen.getByRole('button', { name: /Calls/ }));
    expect(new URLSearchParams(window.location.search).get('order')).toBe('asc');
    expect(await listedTitles()).toEqual(expectedTitles((p) => p.status === 'OPEN', 'calls', 1));
  });

  it('shows E-04 with "Clear filters" when nothing matches, and clearing restores the list', async () => {
    const user = userEvent.setup();
    renderApp('/projects/1/problems?q=no-such-problem', { as: 'developer@example.org' });
    expect(await screen.findByText(E.E04)).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Clear filters' }));
    expect(await listedTitles()).toEqual(expectedTitles((p) => p.status === 'OPEN'));
    expect(window.location.search).toBe('');
  });

  it('shows E-03 with the connection steps for a project without queries', async () => {
    renderApp('/projects/3/problems', { as: 'developer@example.org' });
    expect(await screen.findByText(E.E03)).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Open connection steps' })).toHaveAttribute(
      'href',
      '/projects/3/settings/connection',
    );
  });

  it('shows E-05 when the period has no problems', async () => {
    db.problems = db.problems.filter((p) => p.projectId !== 1);
    renderApp('/projects/1/problems', { as: 'developer@example.org' });
    expect(await screen.findByText(E.E05)).toBeInTheDocument();
  });

  it('offers the period of 30 days when the default period has no problems', async () => {
    const user = userEvent.setup();
    db.problems = db.problems.filter((p) => p.projectId !== 1);
    renderApp('/projects/1/problems', { as: 'developer@example.org' });
    await user.click(await screen.findByRole('button', { name: 'Show the last 30 days' }));
    expect(window.location.search).toBe('?period=30d');
    expect(screen.queryByRole('button', { name: 'Show the last 30 days' })).not.toBeInTheDocument();
  });

  it('shows the connection state in the project switcher and no banner while data arrives (ADR 0060)', async () => {
    renderApp('/projects/1/problems', { as: 'developer@example.org' });
    const [live] = await screen.findAllByRole('link', { name: 'Live, open the Live page' });
    expect(live).toHaveAttribute('href', '/projects/1/live');
    expect(screen.queryByRole('link', { name: 'Check' })).not.toBeInTheDocument();
  });

  it('shows a one-line banner with "Check" when the application stopped sending (ADR 0060)', async () => {
    renderApp('/projects/2/problems', { as: 'developer@example.org' });
    expect(
      await screen.findByText('The application is not connected, last contact 3 h ago.'),
    ).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Check' })).toHaveAttribute(
      'href',
      '/projects/2/settings/connection',
    );
  });

  it('shows I-03 when full table scans are skipped for lack of a database copy', async () => {
    renderApp('/projects/2/problems', { as: 'developer@example.org' });
    expect(await screen.findByText(I.I03, { exact: false })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Open Database copies' })).toHaveAttribute(
      'href',
      '/projects/2/settings/database-copies',
    );
  });

  it('shows ERR-19 with the reference in the pane when the problem fails to load (E2E-4)', async () => {
    server.use(
      http.get('*/api/v1/problems/:id', () =>
        HttpResponse.json({ status: 500, code: 'INTERNAL', reference: 'F9E2-C033' }, { status: 500 }),
      ),
    );
    const user = userEvent.setup();
    renderApp('/projects/1/problems/105', { as: 'developer@example.org' });
    const pane = await screen.findByRole('complementary', { name: 'Problem details' });
    expect(await within(pane).findByText(ERR.ERR19('F9E2-C033'))).toBeInTheDocument();
    server.resetHandlers();
    await user.click(within(pane).getByRole('button', { name: 'Try again' }));
    expect(await within(pane).findByRole('heading', { level: 2 })).toBeInTheDocument();
  });

  it('shows an index suggestion under every problem it addresses, with links to the others (ADR 0034)', async () => {
    const index = db.suggestions.find((s) => s.id === 206);
    if (index) index.linkedProblemIds = [107];
    renderApp('/projects/1/problems/107', { as: 'developer@example.org' });
    const pane = await screen.findByRole('complementary', { name: /Details/ });
    const card = await within(pane).findByRole('article', { name: 'Add an index on visits.pet_id' });
    expect(card).toHaveTextContent('Also addresses 1 other problem: Problem 105');
    expect(within(card).getByRole('link', { name: 'Problem 105' })).toHaveAttribute(
      'href',
      '/projects/1/problems/105',
    );
  });

  it('shows ERR-11 in place with "Try again" and loads the list on retry', async () => {
    server.use(
      http.get(problemsUrl, () =>
        HttpResponse.json({ status: 500, code: 'INTERNAL', reference: '7F3A-21C9' }, { status: 500 }),
      ),
    );
    const user = userEvent.setup();
    renderApp('/projects/1/problems', { as: 'developer@example.org' });
    expect(await screen.findByText(ERR.ERR11('problems'))).toBeInTheDocument();
    // The filter bar stays usable while the list failed.
    expect(screen.getByRole('group', { name: 'Filters' })).toBeInTheDocument();
    server.resetHandlers();
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    expect(await screen.findByRole('link', { name: 'Same query repeated: visits' })).toBeInTheDocument();
    expect(screen.queryByText(ERR.ERR11('problems'))).not.toBeInTheDocument();
  });

  it('shows skeleton rows while a slow list loads', async () => {
    server.use(
      http.get(problemsUrl, async () => {
        await delay('infinite');
        return HttpResponse.json({});
      }),
    );
    renderApp('/projects/1/problems', { as: 'developer@example.org' });
    expect(await screen.findByText('Loading problems')).toBeInTheDocument();
  });
});

describe('Problem details (SCR-06, SC2.2)', () => {
  it('opens a problem in the pane, with the repeat strip, the query and the suggestions', async () => {
    const user = userEvent.setup();
    renderApp('/projects/1/problems', { as: 'tech.lead@example.org' });
    await user.click(await screen.findByRole('link', { name: 'Same query repeated: visits' }));
    const pane = await screen.findByRole('complementary', {
      name: 'Details: Same query repeated: visits',
    });
    expect(window.location.pathname).toBe('/projects/1/problems/101');
    expect(
      within(pane).getByRole('img', {
        name: '21 queries; queries 4-6, 8-10, 12-13, 15-17, 19-21 are the same repeated query',
      }),
    ).toBeInTheDocument();
    expect(within(pane).getByLabelText('Repeated query')).toBeInTheDocument();
    expect(
      within(pane).getByRole('heading', { level: 4, name: 'Load visits in batches' }),
    ).toBeInTheDocument();
    const card = within(pane).getByRole('article', { name: 'Load visits in batches' });
    expect(card).toHaveTextContent('4.6× faster');
    expect(within(card).getByRole('link', { name: 'Open fix: Load visits in batches' })).toHaveAttribute(
      'href',
      '/projects/1/verifications/301',
    );
    expect(
      within(pane).getByRole('link', { name: 'Test fix: Fetch visits with a join' }),
    ).toBeInTheDocument();
    expect(
      within(pane).getByRole('heading', { level: 2, name: 'The same query runs 14 times in one request' }),
    ).toHaveFocus();
    expect(within(pane).getByText('of the database time, 14.2 of 22.9 ms', { exact: false })).toBeVisible();
  });

  it('closes the pane with Escape and keeps the filters of the list', async () => {
    const user = userEvent.setup();
    renderApp('/projects/1/problems/101?type=N_PLUS_ONE', { as: 'developer@example.org' });
    await screen.findByRole('complementary', { name: 'Details: Same query repeated: visits' });
    await user.keyboard('{Escape}');
    await waitFor(() => expect(window.location.pathname).toBe('/projects/1/problems'));
    expect(window.location.search).toBe('?type=N_PLUS_ONE');
    expect(screen.queryByRole('complementary', { name: /Details/ })).not.toBeInTheDocument();
  });

  it('closes the pane with its close button', async () => {
    const user = userEvent.setup();
    renderApp('/projects/1/problems/102', { as: 'developer@example.org' });
    await screen.findByRole('complementary', { name: 'Details: Search without an index: owners' });
    await user.click(screen.getByRole('button', { name: 'Close details' }));
    await waitFor(() => expect(window.location.pathname).toBe('/projects/1/problems'));
  });

  it('opens a direct link as a full page, with the raw numbers closed, a way back and the next problem', async () => {
    const user = userEvent.setup();
    renderApp('/projects/1/problems/102?view=full&type=FULL_SCAN', { as: 'developer@example.org' });
    expect(
      await screen.findByRole('heading', { level: 1, name: 'The database reads all 100,000 rows of owners' }),
    ).toBeInTheDocument();
    expect(screen.getByText('Rows in the table')).not.toBeVisible();
    await user.click(screen.getByText('SQL and raw numbers'));
    expect(screen.getByText('Rows in the table')).toBeVisible();
    expect(screen.getByLabelText('Execution plan')).toBeVisible();
    const crumbs = screen.getByRole('navigation', { name: 'Breadcrumb' });
    expect(within(crumbs).getByRole('link', { name: 'Problems' })).toHaveAttribute(
      'href',
      '/projects/1/problems?type=FULL_SCAN',
    );
    expect(await screen.findByText('1 of 2')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Next problem' })).toHaveAttribute(
      'href',
      expect.stringContaining('/projects/1/problems/105'),
    );
  });

  it('shows where the queries of a chatty request come from, each with its own fix (ADR 0081)', async () => {
    renderApp('/projects/1/problems/108', { as: 'developer@example.org' });
    const pane = await screen.findByRole('complementary', { name: 'Details: Too many queries per request' });
    expect(
      await within(pane).findByRole('heading', { level: 2, name: 'One request runs 21 database queries' }),
    ).toBeInTheDocument();
    expect(
      within(pane).getByRole('img', {
        name: 'Usually 21 queries per request, at most 27; up to 20 is normal',
      }),
    ).toBeInTheDocument();
    const rows = within(within(pane).getByRole('region', { name: 'Where the 21 come from' })).getAllByRole(
      'listitem',
    );
    expect(rows.map((r) => r.textContent)).toEqual([
      expect.stringContaining('visits by pet_id14Load visits in batches4.6× faster'),
      'types by id4',
      expect.stringContaining('owners by last_name1Add an index on owners.last_name'),
      'other 2 queries2',
    ]);
    expect(within(rows[0]!).getByRole('link', { name: 'Open fix: Load visits in batches' })).toHaveAttribute(
      'href',
      '/projects/1/problems/101',
    );
    expect(within(pane).queryByRole('heading', { name: 'How to fix it' })).toBeNull();
    // Always 100% for this type, so it is not shown.
    expect(within(pane).queryByText(/of the database time/)).toBeNull();
  });

  it('opens the filters over an open problem, and Escape closes them first (ADR 0100)', async () => {
    const user = userEvent.setup();
    renderApp('/projects/1/problems/101', { as: 'developer@example.org' });
    const pane = await screen.findByRole('complementary', { name: 'Details: Same query repeated: visits' });
    const button = screen.getByRole('button', { name: 'Filters' });
    expect(button).toHaveAttribute('aria-expanded', 'false');
    expect(screen.getByRole('group', { name: 'Status' })).toBeInTheDocument();
    expect(screen.queryByLabelText('Type')).toBeNull();
    await user.click(button);
    screen.getByLabelText('Type').focus();
    await user.keyboard('{Escape}');
    expect(screen.queryByLabelText('Type')).toBeNull();
    expect(button).toHaveFocus();
    expect(pane).toBeInTheDocument();
  });

  it('opens Live for the period of the list from the queries chart (ADR 0100)', async () => {
    renderApp('/projects/1/problems?period=7d', { as: 'developer@example.org' });
    const tile = await screen.findByRole('region', { name: 'Problem queries' });
    expect(within(tile).getByRole('link', { name: /Open Live/ })).toHaveAttribute(
      'href',
      '/projects/1/live?period=7d',
    );
  });

  it('explains why there is no suggestion (I-05)', async () => {
    renderApp('/projects/1/problems/107?view=full', { as: 'developer@example.org' });
    expect(
      await screen.findByText(I.I05('the table has only 6 rows, so an index would not be used')),
    ).toBeInTheDocument();
  });

  it('disables "Test fix" with I-06 for a suggestion that changes data', async () => {
    renderApp('/projects/1/problems/106?view=full', { as: 'developer@example.org' });
    const note = await screen.findByText(I.I06);
    const button = screen.getByRole('button', { name: /^Test fix/ });
    expect(button).toBeDisabled();
    expect(button).toHaveAttribute('aria-describedby', note.id);
  });

  it('shows no test action to an administrator, who may not start verifications', async () => {
    renderApp('/projects/1/problems/105?view=full', { as: 'admin@example.org' });
    expect(
      await screen.findByRole('heading', { level: 3, name: 'Add an index on visits.pet_id' }),
    ).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: /^Test fix/ })).not.toBeInTheDocument();
  });

  it('links to the running verification instead of offering a second one (ERR-06)', async () => {
    db.verifications.push({
      ...db.verifications[0]!,
      id: 399,
      suggestionId: 206,
      problemId: 105,
      status: 'RUNNING',
      verdict: null,
      finishedAt: null,
    });
    renderApp('/projects/1/problems/105?view=full', { as: 'developer@example.org' });
    expect(await screen.findByRole('link', { name: ERR.ERR06 })).toHaveAttribute(
      'href',
      '/projects/1/verifications/399',
    );
  });
});

describe('AI assistant of a problem (ADR 0051, ADR 0083)', () => {
  // Test data only: the answer below is written by this test, not by a language model.
  const info: AssistantInfo = {
    model: 'test-model',
    fallbackModel: null,
    maxMessageLength: 2000,
    historyMessages: 20,
    historyTtlHours: 24,
    label: 'Generated, not tested',
    promptVersion: '000000000000',
  };
  const message = (id: string, role: 'USER' | 'ASSISTANT', text: string) => ({
    id,
    role,
    text,
    createdAt: '2026-12-03T10:00:01Z',
    language: 'EN' as const,
    containsSql: false,
    changesData: false,
  });

  function assistantOn() {
    const sent: unknown[] = [];
    server.use(
      http.get('*/api/v1/assistant', () => HttpResponse.json(info)),
      http.post('*/api/v1/projects/:projectId/assistant/conversations', async ({ request }) => {
        const body = (await request.json()) as { problemId: number };
        return HttpResponse.json(
          {
            id: 'c-1',
            projectId: 1,
            problemId: body.problemId,
            createdAt: '2026-12-03T10:00:00Z',
            expiresAt: '2026-12-04T10:00:00Z',
            messages: [],
          },
          { status: 201 },
        );
      }),
      http.post('*/api/v1/assistant/conversations/:id/messages', async ({ request }) => {
        sent.push(await request.json());
        return HttpResponse.json({
          question: message('q-1', 'USER', 'Explain this N+1 problem.'),
          answer: {
            ...message('a-1', 'ASSISTANT', 'Test answer: visits load one pet at a time.'),
            label: 'Generated, not tested',
          },
        } satisfies MessageExchange);
      }),
    );
    return sent;
  }

  it('opens beside the details with "Ask AI", empty, and gives focus back when closed (ADR 0083)', async () => {
    const sent = assistantOn();
    const user = userEvent.setup();
    renderApp('/projects/1/problems/101', { as: 'developer@example.org' });
    const pane = await screen.findByRole('complementary', {
      name: 'Details: Same query repeated: visits',
    });
    await user.click(await within(pane).findByRole('button', { name: 'Ask AI' }));
    const chat = screen.getByRole('region', { name: 'AI assistant' });
    expect(within(chat).getByRole('heading', { level: 2, name: 'AI assistant' })).toHaveFocus();
    expect(within(pane).queryByRole('button', { name: 'Ask AI' })).toBeNull();
    expect(screen.queryByRole('dialog')).toBeNull();
    await user.click(await within(chat).findByRole('button', { name: 'Why is it slow?' }));
    expect(await within(chat).findByRole('article', { name: 'Answer of the assistant' })).toBeInTheDocument();
    expect(sent).toHaveLength(1);

    // Escape closes the assistant first, the problem stays open.
    await user.keyboard('{Escape}');
    expect(screen.queryByRole('region', { name: 'AI assistant' })).toBeNull();
    expect(within(pane).getByRole('button', { name: 'Ask AI' })).toHaveFocus();
  });

  it('explains the top problem from the hint on the list', async () => {
    const sent = assistantOn();
    const user = userEvent.setup();
    renderApp('/projects/1/problems', { as: 'developer@example.org' });
    await user.click(await screen.findByRole('button', { name: 'Explain the top problem' }));
    const chat = await screen.findByRole('region', { name: 'AI assistant' });
    const [topTitle] = expectedTitles((p) => p.status === 'OPEN');
    const top = db.problems.find((p) => p.title === topTitle);
    expect(window.location.pathname).toBe(`/projects/1/problems/${top?.id}`);
    expect(await within(chat).findByRole('article', { name: 'Answer of the assistant' })).toBeInTheDocument();
    expect(sent).toHaveLength(1);
  });
});
