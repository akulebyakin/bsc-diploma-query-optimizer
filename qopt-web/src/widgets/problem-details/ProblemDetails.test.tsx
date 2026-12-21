import { screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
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
});
