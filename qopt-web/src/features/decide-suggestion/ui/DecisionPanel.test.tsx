import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { db } from '@/mocks/db';
import type { Suggestion } from '@/shared/api/types';
import { renderWithProviders, signInAs } from '@/test/render';
import { DecisionPanel } from './DecisionPanel';

const shown: Suggestion = {
  id: 201,
  problemId: 101,
  problemTitle: 'Visits loaded one pet at a time',
  kind: 'N_PLUS_ONE_FIX',
  status: 'VERIFIED',
  title: 'Load visits in batches',
  change: '@BatchSize(size = 20) on Pet.visits',
  changesData: false,
  history: [],
};

describe('DecisionPanel (SCR-09, SC3)', () => {
  it('hides the decision buttons from a developer and shows the status only', () => {
    signInAs('developer@example.org');
    renderWithProviders(<DecisionPanel suggestion={shown} verdict="IMPROVES" />);
    expect(screen.queryByRole('button', { name: 'Accept' })).not.toBeInTheDocument();
    expect(screen.getByText('Tested')).toBeInTheDocument();
  });

  it('disables Accept with I-08 when the verdict is not "Improves"', () => {
    signInAs('tech.lead@example.org');
    renderWithProviders(<DecisionPanel suggestion={shown} verdict="INCONCLUSIVE" />);
    expect(screen.getByRole('button', { name: 'Accept' })).toBeDisabled();
    expect(
      screen.getByText('Only suggestions with the verdict "Improves" can be accepted.'),
    ).toBeInTheDocument();
  });

  it('asks for a reason of at least 10 characters before rejecting (V-10)', async () => {
    signInAs('tech.lead@example.org');
    const user = userEvent.setup();
    renderWithProviders(<DecisionPanel suggestion={shown} verdict="IMPROVES" />);
    await user.click(screen.getByRole('button', { name: 'Reject' }));
    const dialog = screen.getByRole('dialog', { name: 'Reject this suggestion?' });
    await user.type(within(dialog).getByLabelText('Reason'), 'too slow');
    await user.click(within(dialog).getByRole('button', { name: 'Reject' }));
    expect(
      await within(dialog).findByText(
        'Write why you reject this suggestion (at least 10 characters). The team will see it.',
      ),
    ).toBeInTheDocument();
  });

  it('shows ERR-09 and overwrites nothing when someone else decided meanwhile (SC3-E2)', async () => {
    signInAs('tech.lead@example.org');
    const user = userEvent.setup();
    renderWithProviders(<DecisionPanel suggestion={shown} verdict="IMPROVES" />);
    // Another tech lead rejects the suggestion after this page was loaded.
    const stored = db.suggestions.find((s) => s.id === 201)!;
    stored.status = 'REJECTED';
    stored.history.push({
      oldStatus: 'VERIFIED',
      newStatus: 'REJECTED',
      changedAt: '2026-11-24T10:41:00Z',
      changedBy: 'A. P.',
      reason: 'Not now.',
    });

    await user.click(screen.getByRole('button', { name: 'Accept' }));
    await user.click(
      within(screen.getByRole('dialog', { name: 'Accept this suggestion?' })).getByRole('button', {
        name: 'Accept',
      }),
    );

    expect(
      await screen.findByText(
        /This suggestion was already rejected by A\. P\. at \d\d:\d\d\. Reload the page to see the current decision\./,
      ),
    ).toBeInTheDocument();
    expect(stored.status).toBe('REJECTED');
  });
});
