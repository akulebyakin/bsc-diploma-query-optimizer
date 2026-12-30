import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { db } from '@/mocks/db';
import type { ProblemDetail } from '@/shared/api/types';
import { renderWithProviders, signInAs } from '@/test/render';
import { ProblemDetails } from './ProblemDetails';

// Test data only: a problem of the check catalog (ADR 0050) with its facts.
const chatty: ProblemDetail = {
  id: 501,
  projectId: 1,
  type: 'CHATTY_REQUEST',
  status: 'OPEN',
  title: 'Many queries per request',
  summary: '27 queries per request',
  endpoint: 'GET /owners',
  placeInCode: 'OwnerController.processFindForm()',
  calls: 40,
  shareOfTime: 0.3,
  totalDurationMs: 1200,
  lastDetectedAt: '2026-12-16T10:00:00Z',
  activity: [],
  leadProblemId: 501,
  sameQuery: [],
  topQueries: [],
  query: 'select o.id from owners o where o.last_name like ?',
  isReadQuery: true,
  callPath: ['OwnerController.processFindForm()'],
  facts: [
    { name: 'statements_per_request', label: 'statements per request (median)', value: '27', unit: null },
    { name: 'threshold', label: 'threshold', value: '20', unit: 'statements' },
    {
      name: 'advice',
      label: 'advice',
      value: 'Load the page and its children in fewer queries.',
      unit: null,
    },
    { name: 'no_suggestion_reason', label: 'no suggestion', value: 'advice only', unit: null },
  ],
  noSuggestionReason: 'advice only',
  fixTitle: 'Send fewer queries',
  suggestions: [],
};

describe('ProblemDetails', () => {
  it('lists the facts of a catalog check and shows its advice once', () => {
    signInAs('developer@example.org');
    renderWithProviders(<ProblemDetails problem={chatty} projectId={1} headingLevel={1} />);
    expect(screen.getByText('statements per request (median)')).toBeInTheDocument();
    expect(screen.getByText('27')).toBeInTheDocument();
    expect(screen.getByText('20 statements')).toBeInTheDocument();
    expect(screen.getAllByText('Load the page and its children in fewer queries.')).toHaveLength(1);
    // The advice and the reason are shown as text, not as rows of the list.
    expect(screen.queryByText('no suggestion')).toBeNull();
  });

  it('compares the trace before and after (ADR 0065)', () => {
    signInAs('developer@example.org');
    const measure = (run: number, at: string, perRequest: number) => ({
      analysisRunId: run,
      measuredAt: at,
      requests: 10,
      executionsPerRequest: perRequest,
      statementsPerRequest: perRequest + 2,
      maxBatchSize: 1,
    });
    const traced: ProblemDetail = {
      ...chatty,
      status: 'NOT_DETECTED',
      trace: {
        before: measure(1, '2026-12-16T10:00:00Z', 19),
        after: measure(2, '2026-12-17T10:00:00Z', 2),
        change: 'FEWER',
      },
    };
    renderWithProviders(<ProblemDetails problem={traced} projectId={1} headingLevel={1} />);
    expect(screen.getByText('First / latest analysis')).toBeInTheDocument();
    expect(screen.getByText('Fewer runs')).toBeInTheDocument();
    expect(screen.getByRole('rowheader', { name: /First found/, hidden: true })).toBeInTheDocument();
    expect(screen.getByRole('rowheader', { name: /Latest/, hidden: true })).toBeInTheDocument();
    expect(screen.getByText('19')).toBeInTheDocument();
    expect(screen.getByText('2.0')).toBeInTheDocument();
  });

  it('says "Not measured" for an unknown share and links the other findings of the query', () => {
    signInAs('developer@example.org');
    renderWithProviders(
      <ProblemDetails
        problem={{
          ...chatty,
          type: 'EAGER_FETCH',
          shareOfTime: null,
          sameQuery: [
            {
              id: 502,
              type: 'IN_MEMORY_PAGINATION',
              title: 'Pagination in memory of Order.lines',
              likelyCause: true,
            },
          ],
        }}
        projectId={1}
        headingLevel={1}
      />,
    );
    expect(screen.getByText('Not measured')).toBeInTheDocument();
    expect(screen.queryByText('0%')).toBeNull();
    expect(screen.getByRole('link', { name: 'Pagination in memory of Order.lines' })).toHaveAttribute(
      'href',
      '/projects/1/problems/502',
    );
  });

  it('shows no query for a setting, and one full stop after the reason', () => {
    signInAs('developer@example.org');
    renderWithProviders(
      <ProblemDetails
        problem={{
          ...chatty,
          type: 'OPEN_SESSION_IN_VIEW',
          callPath: [],
          facts: [],
          noSuggestionReason: 'it is a setting.',
        }}
        projectId={1}
        headingLevel={1}
      />,
    );
    expect(screen.queryByText(/from owners/)).toBeNull();
    expect(screen.getByText('No automatic fix: it is a setting.')).toBeInTheDocument();
  });

  it('shows no comparison before the first measured analysis', () => {
    signInAs('developer@example.org');
    renderWithProviders(<ProblemDetails problem={chatty} projectId={1} headingLevel={2} />);
    expect(screen.queryByText('First / latest analysis')).toBeNull();
  });

  describe('after a fix', () => {
    const problem = (): ProblemDetail => ({
      ...chatty,
      id: 101,
      type: 'WRITE_ONE_BY_ONE',
      measure: { value: 12, unit: 'TIMES' },
    });
    const plan = (lostAt: string | null) =>
      db.fixPlan.push({
        id: 1,
        projectId: 1,
        problemId: 101,
        suggestionId: null,
        addedAt: '2026-12-28T15:00:00Z',
        codeChangedAt: '2026-12-28T17:04:00Z',
        lostAt,
        mergedPullRequest: { number: 9, url: 'https://github.com/example/shop/pull/9' },
      });

    it('shows the problem in the past, the numbers and a quiet way back', async () => {
      signInAs('developer@example.org');
      plan(null);
      renderWithProviders(<ProblemDetails problem={problem()} projectId={1} headingLevel={1} />);
      expect(await screen.findByRole('heading', { name: 'Fixed' })).toBeInTheDocument();
      expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('12 rows were written one by one');
      expect(screen.getByText('After the fix')).toBeInTheDocument();
      expect(screen.queryByText('Now')).not.toBeInTheDocument();
      expect(screen.getByRole('link', { name: 'Pull request #9' })).toBeInTheDocument();
      expect(screen.getByRole('button', { name: 'Not fixed? Back to the plan' })).toBeInTheDocument();
    });

    it('says that the problem is back since a restart, and puts the fix into the plan again (ADR 0114)', async () => {
      const user = userEvent.setup();
      signInAs('developer@example.org');
      plan('2026-12-29T14:01:00Z');
      renderWithProviders(<ProblemDetails problem={problem()} projectId={1} headingLevel={1} />);
      expect(await screen.findByRole('heading', { name: 'The problem is back' })).toBeInTheDocument();
      expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('12 rows are written one by one');
      expect(screen.getByText('Now')).toBeInTheDocument();
      expect(screen.getByText(/^The fix has no effect since the restart on 29 Dec 2026/)).toBeInTheDocument();
      await user.click(screen.getByRole('button', { name: 'Back to the plan' }));
      const dialog = await screen.findByRole('dialog');
      expect(dialog).toHaveTextContent('Your code does not change.');
      await user.click(screen.getAllByRole('button', { name: 'Back to the plan' }).at(-1)!);
      await waitFor(() => expect(db.fixPlan[0]!.codeChangedAt).toBeNull());
      await waitFor(() =>
        expect(screen.queryByRole('heading', { name: 'The problem is back' })).not.toBeInTheDocument(),
      );
    });
  });
});
