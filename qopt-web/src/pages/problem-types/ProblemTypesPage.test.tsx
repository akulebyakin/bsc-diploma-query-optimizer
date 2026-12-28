import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { problemTypes } from '@/entities/problem';
import catalogue from '@/mocks/problem-types.json';
import { server } from '@/mocks/server';
import { renderApp } from '@/test/render';

const developer = { as: 'developer@example.org' };
const list = () => screen.findByRole('navigation', { name: 'Problem types' });
const extra = { ...catalogue[4]!, type: 'TOP_N_SORT', name: 'Sort without an index' };
const width = window.innerWidth;

afterEach(() => {
  localStorage.removeItem('qopt.problem-types.known');
  window.innerWidth = width;
});

describe('Problem types (ADR 0084)', () => {
  it('lists every type of the server under its group and describes the first one', async () => {
    renderApp('/problem-types', developer);
    const nav = await list();
    expect(within(nav).getAllByRole('link')).toHaveLength(catalogue.length);
    expect(
      within(nav)
        .getAllByRole('heading')
        .map((h) => h.textContent),
    ).toEqual([...new Set(catalogue.map((t) => t.group))]);
    const card = screen.getByRole('article', { name: 'Repeated queries (N+1)' });
    expect(card).toHaveTextContent(catalogue[0]!.description);
    await userEvent
      .setup()
      .click(within(card).getByRole('button', { name: 'When it is found and how the fix is checked' }));
    expect(card).toHaveTextContent(catalogue[0]!.foundWhen);
  });

  it('names the types as the rest of the application does', () => {
    expect(Object.fromEntries(catalogue.map((t) => [t.type, t.name]))).toEqual(
      Object.fromEntries(Object.entries(problemTypes).map(([type, t]) => [type, t.long])),
    );
  });

  it('opens a type at its own address and links to its open problems', async () => {
    const user = userEvent.setup();
    renderApp('/problem-types', developer);
    await user.click(within(await list()).getByRole('link', { name: /Full table scan/ }));
    expect(window.location.pathname).toBe('/problem-types/FULL_SCAN');
    const card = screen.getByRole('article', { name: 'Full table scan' });
    expect(await within(card).findByRole('link', { name: /Open in this project: \d+/ })).toHaveAttribute(
      'href',
      '/projects/1/problems?type=FULL_SCAN',
    );
  });

  it('searches and narrows the list to the types found in the project', async () => {
    const user = userEvent.setup();
    renderApp('/problem-types', developer);
    const nav = await list();
    const found = await screen.findByRole('radio', { name: 'Found in this project 3' });
    await user.click(found);
    expect(within(nav).getAllByRole('link')).toHaveLength(3);
    await user.type(within(nav).getByRole('searchbox'), 'no such problem');
    expect(within(nav).getByText('Nothing found.')).toBeInTheDocument();
  });

  it('shows a check added on the server without a change here and marks it as new', async () => {
    localStorage.setItem('qopt.problem-types.known', JSON.stringify(catalogue.map((t) => t.type)));
    server.use(http.get('*/api/v1/problem-types', () => HttpResponse.json([...catalogue, extra])));
    renderApp('/problem-types', developer);
    const link = within(await list()).getByRole('link', { name: /Sort without an index/ });
    expect(await within(link).findByText('New')).toBeInTheDocument();
    expect(within(await list()).getAllByText('New')).toHaveLength(1);
    expect(screen.getByRole('article', { name: 'Sort without an index' })).toBeInTheDocument();
    await waitFor(() => expect(localStorage.getItem('qopt.problem-types.known')).toContain('TOP_N_SORT'));
  });

  it('keeps the other pages when the list cannot be read, and offers another try on its own page', async () => {
    server.use(
      http.get('*/api/v1/problem-types', () =>
        HttpResponse.json({ status: 404, code: 'NOT_FOUND' }, { status: 404 }),
      ),
    );
    const { unmount } = renderApp('/projects/1/problems', developer);
    expect(await screen.findByRole('link', { name: 'Too many queries per request' })).toBeInTheDocument();
    unmount();
    renderApp('/problem-types', developer);
    expect(await screen.findByRole('button', { name: 'Try again' })).toBeInTheDocument();
  });

  it('marks nothing as new on the first visit', async () => {
    renderApp('/problem-types', developer);
    expect(within(await list()).queryByText('New')).toBeNull();
  });

  it('is open to a guest, without counts and the assistant', async () => {
    renderApp('/problem-types/FULL_SCAN');
    expect(await screen.findByRole('article', { name: 'Full table scan' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Sign in' })).toHaveAttribute(
      'href',
      `/sign-in?next=${encodeURIComponent('/problem-types/FULL_SCAN')}`,
    );
    expect(screen.queryByRole('radio')).toBeNull();
    expect(screen.queryByRole('button', { name: 'Ask AI' })).toBeNull();
    expect(screen.queryByText(/Open in this project/)).toBeNull();
  });

  it('says "Page not found" for an unknown type', async () => {
    renderApp('/problem-types/NO_SUCH', developer);
    expect(await screen.findByRole('heading', { name: 'Page not found' })).toBeInTheDocument();
  });

  it('asks the assistant about the open type, and only when "Ask AI" was pressed', async () => {
    window.innerWidth = 1440;
    const created: unknown[] = [];
    const sent: unknown[] = [];
    const time = '2026-12-25T10:00:00Z';
    server.use(
      http.get('*/api/v1/assistant', () => HttpResponse.json({ maxMessageLength: 2000 })),
      http.post('*/api/v1/projects/1/assistant/conversations', async ({ request }) => {
        const body = (await request.json()) as { problemType: string };
        created.push(body);
        return HttpResponse.json(
          {
            id: `c${created.length}`,
            projectId: 1,
            problemId: null,
            problemType: body.problemType,
            createdAt: time,
            expiresAt: time,
            messages: [],
          },
          { status: 201 },
        );
      }),
      http.post('*/api/v1/assistant/conversations/:id/messages', async ({ request }) => {
        const body = (await request.json()) as { template: string };
        sent.push(body);
        const message = { language: 'EN', createdAt: time, sources: null, feedback: null };
        return HttpResponse.json({
          question: { ...message, id: 'q', role: 'USER', text: 'Long prompt', template: body.template },
          answer: { ...message, id: 'a', role: 'ASSISTANT', text: 'Test answer.', template: null },
        });
      }),
    );
    vi.spyOn(navigator, 'languages', 'get').mockReturnValue(['en-US']);
    const user = userEvent.setup();
    renderApp('/problem-types', developer);
    await user.click(await screen.findByRole('button', { name: 'Ask AI' }));
    const panel = await screen.findByRole('region', { name: 'AI assistant' });
    expect(await within(panel).findByText('Test answer.')).toBeInTheDocument();
    expect(within(panel).getByText('Explain simply')).toBeInTheDocument();
    expect(created).toEqual([{ problemType: 'N_PLUS_ONE' }]);
    expect(sent).toEqual([{ template: 'EXPLAIN_PROBLEM_TYPE', language: 'EN' }]);

    // Another type: a new conversation with the three ready questions, nothing is asked by itself.
    const other = within(await list()).getByRole('link', { name: /Duplicate index/ });
    await user.click(other);
    expect(await screen.findByRole('button', { name: 'Explain simply' })).toBeInTheDocument();
    expect(created).toHaveLength(2);
    expect(sent).toHaveLength(1);
    expect(other).toHaveFocus();

    await user.click(screen.getByRole('button', { name: 'Close' }));
    expect(screen.getByRole('button', { name: 'Ask AI' })).toHaveFocus();
  });
});
