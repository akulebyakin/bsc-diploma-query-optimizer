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
  const sorted = db.problems
    .filter((p) => p.projectId === 1 && Date.now() - new Date(p.lastDetectedAt).getTime() <= DAY_MS)
    .filter(keep)
    .sort(
      (a, b) =>
        dir * ((a[by] ?? 0) - (b[by] ?? 0)) ||
        dir * ((a.shareOfTime ?? 0) - (b.shareOfTime ?? 0)) ||
        a.id - b.id,
    );
  // the problems of one endpoint stand together, too many queries first (ADR 0111)
  const endpoints = [...new Set(sorted.map((p) => p.endpoint))];
  const first = (p: (typeof sorted)[number]) => (p.type === 'CHATTY_REQUEST' ? 0 : 1);
  return endpoints
    .flatMap((e) => sorted.filter((p) => p.endpoint === e).sort((a, b) => first(a) - first(b)))
    .map((p) => p.title);
}

async function listedTitles() {
  const table = await screen.findByRole('table', { name: /Problems/ });
  return within(table)
    .getAllByRole('row')
    .slice(1)
    .flatMap((r) =>
      within(r)
        .queryAllByRole('link')
        .map((link) => link.textContent),
    );
}

describe('ProblemsPage (SCR-05, SC2.1)', () => {
  it('lists the open problems of the last 24 hours, most expensive first', async () => {
    renderApp('/projects/1/problems', { as: 'developer@example.org' });
    expect(await screen.findByRole('heading', { level: 1, name: 'Problems' })).toBeInTheDocument();
    expect(await listedTitles()).toEqual(expectedTitles((p) => p.status === 'OPEN'));
  });

  it('has a tab for what to do, what is planned and what is rejected, with its count', async () => {
    const user = userEvent.setup();
    db.fixPlan.push({
      id: 1,
      projectId: 1,
      problemId: 101,
      suggestionId: 201,
      addedAt: new Date().toISOString(),
      codeChangedAt: null,
    });
    renderApp('/projects/1/problems', { as: 'developer@example.org' });
    const status = await screen.findByRole('group', { name: 'Status' });
    // The only problem of the group 108 is in the plan, so the group has nothing to do here (ADR 0110).
    const open = expectedTitles((p) => p.status === 'OPEN' && p.id !== 101 && p.id !== 108);
    expect(await within(status).findByRole('radio', { name: `To do ${open.length}` })).toBeChecked();
    expect(await listedTitles()).toEqual(open);
    await user.click(within(status).getByRole('radio', { name: 'In plan 1' }));
    expect(await listedTitles()).toEqual(['Too many queries per request', 'Same query repeated: visits']);
    // fixed problems have a page of their own
    expect(within(status).queryByRole('radio', { name: /^Fixed/ })).not.toBeInTheDocument();
    expect(within(status).getByRole('radio', { name: /^Rejected \d/ })).toBeInTheDocument();
  });

  it('says where to start: the problem whose fix already showed a gain', async () => {
    renderApp('/projects/1/problems', { as: 'developer@example.org' });
    const next = await screen.findByRole('region', { name: 'Next step' });
    expect(await within(next).findByText('Fix: 4.6× faster')).toBeInTheDocument();
    expect(within(next).getByRole('link', { name: 'Choose a fix' })).toHaveAttribute(
      'href',
      '/projects/1/problems/101',
    );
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

    await user.click(await screen.findByRole('checkbox', { name: 'GET /owners' }));
    expect(await listedTitles()).toEqual(
      expectedTitles((p) => p.status === 'OPEN' && p.type === 'FULL_SCAN' && p.endpoint === 'GET /owners'),
    );
  });

  it('reads the filters of a shared link and lists the fixed problems', async () => {
    renderApp('/projects/1/problems?status=NOT_DETECTED&period=30d', { as: 'developer@example.org' });
    const table = await screen.findByRole('table', { name: 'Fixed problems, newest first' });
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

  it('reverses the order when the sorted column is pressed', async () => {
    const user = userEvent.setup();
    renderApp('/projects/1/problems', { as: 'developer@example.org' });
    await listedTitles();
    await user.click(screen.getByRole('button', { name: /^Share of SQL time/ }));
    expect(new URLSearchParams(window.location.search).get('order')).toBe('asc');
    const single = (titles: string[]) => titles.filter((t) => t !== 'Too many queries per request');
    const listed = await listedTitles();
    expect(single(listed)).toEqual(single(expectedTitles((p) => p.status === 'OPEN', 'shareOfTime', 1)));
    // the group stays above its problem in either direction
    expect(listed.indexOf('Same query repeated: visits')).toBeGreaterThan(
      listed.indexOf('Too many queries per request'),
    );
  });

  it('counts the problems of a group and not the group (ADR 0110)', async () => {
    renderApp('/projects/1/problems', { as: 'developer@example.org' });
    const listed = await listedTitles();
    const status = await screen.findByRole('group', { name: 'Status' });
    expect(within(status).getByRole('radio', { name: `To do ${listed.length - 1}` })).toBeChecked();
    expect(screen.getByRole('row', { name: /Too many queries per request/ })).toHaveTextContent(
      /\d problems?/,
    );
  });

  it('keeps rejected problems, which the platform sends only when asked for every status', async () => {
    const user = userEvent.setup();
    const p = db.problems.find((x) => x.id === 105)!;
    p.status = 'WONT_FIX';
    p.wontFix = { reason: 'Small table', markedAt: new Date().toISOString(), markedBy: 'L. L.' };
    renderApp('/projects/1/problems', { as: 'tech.lead@example.org' });
    const status = await screen.findByRole('group', { name: 'Status' });
    await user.click(await within(status).findByRole('radio', { name: /^Rejected [1-9]/ }));
    expect(await screen.findByRole('table', { name: 'Rejected problems' })).toHaveTextContent('Small table');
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

  it('offers an index at every problem it solves, and plans it for all of them (ADR 0034)', async () => {
    const user = userEvent.setup();
    const index = db.suggestions.find((s) => s.id === 206);
    if (index) index.linkedProblemIds = [107];
    renderApp('/projects/1/problems/107', { as: 'developer@example.org' });
    const pane = await screen.findByRole('complementary', { name: /Details/ });
    expect(await within(pane).findByText('Add an index on visits.pet_id')).toBeInTheDocument();
    await user.click(within(pane).getByRole('button', { name: 'Add to plan' }));
    expect(await within(pane).findByText('In the plan')).toBeInTheDocument();
    expect(await screen.findByRole('radio', { name: 'In plan 2' })).toBeInTheDocument();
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
  it('opens a problem in the pane, with the repeat strip, the fixes and one decision', async () => {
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
    const fixes = within(pane).getByRole('radiogroup', { name: 'Fixes' });
    expect(within(fixes).getByRole('radio', { name: 'Load visits in batches' })).toBeChecked();
    expect(within(fixes).getByText('4.6× faster')).toBeInTheDocument();
    expect(within(fixes).getByRole('link', { name: 'Details' })).toHaveAttribute(
      'href',
      '/projects/1/verifications/301',
    );
    // one decision for the problem, both sides next to each other
    expect(within(pane).getByRole('button', { name: 'Add to plan' }).nextElementSibling).toBe(
      within(pane).getByRole('button', { name: 'Reject' }),
    );
    expect(
      within(pane).getByRole('heading', { level: 2, name: 'The same query runs 14 times in one request' }),
    ).toHaveFocus();
    expect(within(pane).getByText(/of the SQL time of this endpoint$/)).toBeVisible();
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

  it('shows a chatty request as a group and plans its problems from there (ADR 0110)', async () => {
    const user = userEvent.setup();
    const part = db.problems.find((p) => p.id === 101)!;
    db.problems.push({ ...part, id: 190, type: 'SEQUENCE_PER_ROW', title: 'Sequence call per new row' });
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
    expect(
      within(pane).getByRole('heading', { level: 3, name: 'To fix this, fix 2 problems' }),
    ).toBeInTheDocument();
    const own = db.suggestions.filter((s) => s.problemId === 101).length;
    expect(own).toBeGreaterThan(0);
    const row = (title: string) => within(pane).getByRole('link', { name: title }).closest('li')!;
    expect(row('Sequence call per new row')).toHaveTextContent('Not in the plan');
    await user.click(
      await within(pane).findByRole('button', { name: 'Add to plan: Sequence call per new row' }),
    );
    await within(row('Sequence call per new row')).findByText('In the plan');
    expect(within(pane).getByRole('link', { name: 'Open Fix plan' })).toHaveAttribute(
      'href',
      '/projects/1/fix-plan',
    );
    expect(db.fixPlan).toHaveLength(1);
    // its own problem has several fixes, so one is chosen on its page
    expect(row('Same query repeated: visits')).toHaveTextContent('Not in the plan');
    // Always 100% for this type, so it is not shown.
    expect(within(pane).queryByText(/of the SQL time/)).toBeNull();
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

  it('explains why there is no suggestion (I-05)', async () => {
    renderApp('/projects/1/problems/107?view=full', { as: 'developer@example.org' });
    expect(
      await screen.findByText(I.I05('the table has only 6 rows, so an index would not be used')),
    ).toBeInTheDocument();
  });

  it('says that a fix which changes data is still to be checked, and where', async () => {
    renderApp('/projects/1/problems/106?view=full', { as: 'developer@example.org' });
    expect(
      await screen.findByText("Can't be tested on a copy. After the change, check it in the running app."),
    ).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Test now' })).not.toBeInTheDocument();
  });

  it('shows no action to an administrator, who may not plan or test', async () => {
    renderApp('/projects/1/problems/105?view=full', { as: 'admin@example.org' });
    expect(await screen.findByText('Add an index on visits.pet_id')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Test now' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Add to plan' })).not.toBeInTheDocument();
  });

  it('shows the running test instead of offering a second one', async () => {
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
    expect(await screen.findByRole('progressbar')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Test now' })).not.toBeInTheDocument();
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
});
