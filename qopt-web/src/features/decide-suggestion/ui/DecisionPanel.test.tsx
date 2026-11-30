import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import { db } from '@/mocks/db';
import { server } from '@/mocks/server';
import { ERR, V } from '@/shared/config/messages';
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
  problemIds: [101],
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

  it('rejects with a reason, shows S-05 and saves the reason in the history', async () => {
    signInAs('tech.lead@example.org');
    const user = userEvent.setup();
    renderWithProviders(<DecisionPanel suggestion={shown} verdict="IMPROVES" />);
    await user.click(screen.getByRole('button', { name: 'Reject' }));
    const dialog = screen.getByRole('dialog', { name: 'Reject this suggestion?' });
    await user.type(within(dialog).getByLabelText('Reason'), 'The batch size hides a missing index.');
    expect(within(dialog).getByText('37 / 500')).toBeInTheDocument();
    await user.click(within(dialog).getByRole('button', { name: 'Reject' }));
    expect(
      await screen.findByText('Suggestion rejected. The reason is saved in the history.'),
    ).toBeInTheDocument();
    const stored = db.suggestions.find((s) => s.id === 201)!;
    expect(stored.status).toBe('REJECTED');
    expect(stored.history.at(-1)?.reason).toBe('The batch size hides a missing index.');
  });

  it('shows V-11 when the reason is longer than 500 characters', async () => {
    signInAs('tech.lead@example.org');
    const user = userEvent.setup();
    renderWithProviders(<DecisionPanel suggestion={shown} verdict="IMPROVES" />);
    await user.click(screen.getByRole('button', { name: 'Reject' }));
    const dialog = screen.getByRole('dialog', { name: 'Reject this suggestion?' });
    await user.click(within(dialog).getByLabelText('Reason'));
    await user.paste('x'.repeat(501));
    await user.click(within(dialog).getByRole('button', { name: 'Reject' }));
    expect(await within(dialog).findByText(V.V11(501))).toBeInTheDocument();
    expect(db.suggestions.find((s) => s.id === 201)?.status).toBe('VERIFIED');
  });

  it('closes the dialog with Cancel and sends nothing', async () => {
    signInAs('tech.lead@example.org');
    const user = userEvent.setup();
    renderWithProviders(<DecisionPanel suggestion={shown} verdict="IMPROVES" />);
    await user.click(screen.getByRole('button', { name: 'Accept' }));
    await user.click(
      within(screen.getByRole('dialog', { name: 'Accept this suggestion?' })).getByRole('button', {
        name: 'Cancel',
      }),
    );
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(db.suggestions.find((s) => s.id === 201)?.status).toBe('VERIFIED');
  });

  it('shows "Reopen decision" instead of the buttons for a decided suggestion', () => {
    signInAs('tech.lead@example.org');
    renderWithProviders(<DecisionPanel suggestion={{ ...shown, status: 'ACCEPTED' }} verdict="IMPROVES" />);
    expect(screen.getByRole('button', { name: 'Reopen decision' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Accept' })).not.toBeInTheDocument();
  });

  it('lists the history newest first, with the reason quoted', () => {
    signInAs('developer@example.org');
    renderWithProviders(
      <DecisionPanel
        suggestion={{
          ...shown,
          status: 'REJECTED',
          history: [
            {
              oldStatus: null,
              newStatus: 'UNVERIFIED',
              changedAt: '2026-11-20T09:00:00Z',
              changedBy: null,
              reason: null,
            },
            {
              oldStatus: 'UNVERIFIED',
              newStatus: 'REJECTED',
              changedAt: '2026-11-21T09:00:00Z',
              changedBy: 'A. P.',
              reason: 'Not now.',
            },
          ],
        }}
        verdict="NEUTRAL"
      />,
    );
    const items = within(screen.getByRole('list', { name: 'History' })).getAllByRole('listitem');
    expect(items[0]).toHaveTextContent(/^Rejected by A\. P\./);
    expect(items[0]).toHaveTextContent('Not now.');
    expect(items[1]).toHaveTextContent(/^Created by the platform/);
  });

  it('shows ERR-17 in the panel when the server refuses the decision (403)', async () => {
    server.use(
      http.post('*/api/v1/suggestions/:id/decision', () =>
        HttpResponse.json({ status: 403, code: 'FORBIDDEN' }, { status: 403 }),
      ),
    );
    signInAs('tech.lead@example.org');
    const user = userEvent.setup();
    renderWithProviders(<DecisionPanel suggestion={shown} verdict="IMPROVES" />);
    await user.click(screen.getByRole('button', { name: 'Accept' }));
    await user.click(
      within(screen.getByRole('dialog', { name: 'Accept this suggestion?' })).getByRole('button', {
        name: 'Accept',
      }),
    );
    expect(await screen.findByRole('alert')).toHaveTextContent(ERR.ERR17);
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
  });

  it.each([
    [
      'a server error',
      () => HttpResponse.json({ status: 500, code: 'INTERNAL', reference: 'R-1' }, { status: 500 }),
      ERR.ERR19('R-1'),
    ],
    ['a lost connection', () => HttpResponse.error(), ERR.ERR13],
  ])('keeps the dialog open and shows a toast for %s', async (_name, reply, text) => {
    server.use(http.post('*/api/v1/suggestions/:id/decision', reply));
    signInAs('tech.lead@example.org');
    const user = userEvent.setup();
    renderWithProviders(<DecisionPanel suggestion={shown} verdict="IMPROVES" />);
    await user.click(screen.getByRole('button', { name: 'Accept' }));
    const dialog = screen.getByRole('dialog', { name: 'Accept this suggestion?' });
    await user.click(within(dialog).getByRole('button', { name: 'Accept' }));
    expect(await screen.findByText(text)).toBeInTheDocument();
    expect(dialog).toBeInTheDocument();
  });
});
