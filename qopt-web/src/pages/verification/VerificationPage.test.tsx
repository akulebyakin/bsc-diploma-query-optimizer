import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import { resultNumbers } from '@/mocks/data';
import { db } from '@/mocks/db';
import { server } from '@/mocks/server';
import type { Verification } from '@/shared/api';
import { ERR, I } from '@/shared/config/messages';
import { renderApp } from '@/test/render';

const oneUrl = '*/api/v1/verifications/:id';

function verification(patch: Partial<Verification>): Verification {
  return {
    id: 500,
    suggestionId: 206,
    suggestionTitle: 'Add an index on visits.pet_id',
    problemId: 105,
    status: 'RUNNING',
    requestedAt: new Date().toISOString(),
    startedAt: new Date().toISOString(),
    finishedAt: null,
    requestedBy: 'D. K.',
    repetitions: 10,
    queuePosition: null,
    step: null,
    run: null,
    secondsLeft: null,
    failureReason: null,
    verdict: null,
    ...patch,
  };
}

function serve(v: Verification) {
  server.use(http.get(oneUrl, () => HttpResponse.json(v)));
}

describe('VerificationPage: result (SCR-09, SC2.5, SC3.3)', () => {
  it('shows every recorded plan pair; for an N+1 fix the child statement against the batch (ADR 0043)', async () => {
    const user = userEvent.setup();
    renderApp('/projects/1/verifications/301', { as: 'developer@example.org' });
    await user.click(await screen.findByRole('tab', { name: 'What changed' }));
    await user.click(screen.getByText('PostgreSQL plans'));
    expect(screen.getByRole('region', { name: 'Plans of parent' })).toBeInTheDocument();
    const batch = screen.getByRole('region', { name: 'Plans of child -> batch' });
    const after = within(batch).getByRole('list', { name: 'Plan tree after' });
    expect(within(after).getByText('Index Scan using visits_pet_id_idx on visits v')).toBeInTheDocument();
    expect(within(after).getByText('estimate changed')).toBeInTheDocument();
  });

  it('names the fix, answers with the verdict and the speedup, and shows the numbers and measured runs', async () => {
    const user = userEvent.setup();
    renderApp('/projects/1/verifications/301', { as: 'developer@example.org' });
    expect(
      await screen.findByRole('heading', { level: 1, name: 'Load visits in batches' }),
    ).toBeInTheDocument();
    const summary = await screen.findByRole('region', { name: 'Summary' });
    expect(within(summary).getByText('Improves')).toBeInTheDocument();
    // Speedup is 1 / ratio of geometric means (1 / 0.22), not the ratio of medians 14.2 / 3.1 (E2E-7).
    expect(within(summary).getByText('4.5x faster')).toBeInTheDocument();
    expect(within(summary).getByText('95% range 4.3x to 4.8x')).toBeInTheDocument();
    expect(
      within(summary).getByRole('group', { name: /10 runs before the change, median 14.2 ms/ }),
    ).toBeInTheDocument();
    await user.click(within(summary).getByRole('button', { name: 'More information' }));
    expect(within(summary).getByRole('note')).toHaveTextContent(/consistent enough to be sure/);

    const numbers = screen.getByRole('tabpanel', { name: 'Numbers' });
    expect(within(numbers).getByText('was 14.5 ms')).toBeInTheDocument();
    await user.click(within(numbers).getByText('Measured runs'));
    // 10 runs before and 10 after, plus the header row.
    expect(within(screen.getByRole('table', { name: /Measured runs/ })).getAllByRole('row')).toHaveLength(21);
    expect(document.title).toBe('Verification result - Query Optimizer');
  });

  it('marks a noisy baseline without questioning the verdict (ADR 0074)', async () => {
    const numbers = resultNumbers[301]!;
    const quiet = numbers.baselineCv;
    numbers.baselineCv = 0.14;
    try {
      renderApp('/projects/1/verifications/301', { as: 'developer@example.org' });
      const panel = await screen.findByRole('tabpanel', { name: 'Numbers' });
      expect(within(panel).getByText('14%')).toBeInTheDocument();
      expect(within(panel).getByText('high: a busy machine or short runs')).toBeInTheDocument();
    } finally {
      numbers.baselineCv = quiet;
    }
  });

  it('copies the fix', async () => {
    const user = userEvent.setup();
    renderApp('/projects/1/verifications/301', { as: 'developer@example.org' });
    await user.click(await screen.findByRole('button', { name: 'Copy the fix' }));
    expect(await screen.findByText('Copied.')).toBeInTheDocument();
    expect(await navigator.clipboard.readText()).toBe('@BatchSize(size = 20) on Pet.visits');
  });

  it('moves between the evidence tabs with the arrow keys and opens the one named in the URL', async () => {
    const user = userEvent.setup();
    renderApp('/projects/1/verifications/301?show=history', { as: 'developer@example.org' });
    const history = await screen.findByRole('tab', { name: 'History' });
    expect(history).toHaveAttribute('aria-selected', 'true');
    history.focus();
    await user.keyboard('{ArrowRight}');
    expect(screen.getByRole('tab', { name: 'Numbers' })).toHaveFocus();
    expect(screen.getByRole('tabpanel', { name: 'Numbers' })).toBeInTheDocument();
    await user.keyboard('{End}');
    expect(screen.getByRole('list', { name: 'History' })).toBeInTheDocument();
  });

  it('opens the evidence in place on a phone, one section at a time', async () => {
    const width = window.innerWidth;
    window.innerWidth = 390;
    try {
      const user = userEvent.setup();
      renderApp('/projects/1/verifications/301', { as: 'developer@example.org' });
      const numbers = await screen.findByRole('button', { name: 'Numbers' });
      expect(numbers).toHaveAttribute('aria-expanded', 'false');
      await user.click(numbers);
      expect(screen.getByText('Typical request (median)')).toBeInTheDocument();
      await user.click(screen.getByRole('button', { name: 'History' }));
      expect(numbers).toHaveAttribute('aria-expanded', 'false');
      expect(screen.getByRole('list', { name: 'History' })).toBeInTheDocument();
    } finally {
      window.innerWidth = width;
    }
  });

  it('shows how much SQL time an index saves per request (ADR 0086)', async () => {
    const index = db.verifications.find((v) => v.id === 302);
    if (index) index.verdict = 'IMPROVES';
    renderApp('/projects/1/verifications/302', { as: 'developer@example.org' });
    expect(await screen.findByText(/^Saves about .* SQL time per request$/)).toBeInTheDocument();
  });

  it('names the replayed period (ADR 0086)', async () => {
    renderApp('/projects/1/verifications/301?show=conditions', { as: 'developer@example.org' });
    expect(await screen.findByText('Recorded executions of the query, last 24 hours')).toBeInTheDocument();
    expect(screen.queryByText('null')).not.toBeInTheDocument();
  });

  it('shows ERR-19 with the reference when the result fails to load (E2E-4)', async () => {
    server.use(
      http.get('*/api/v1/verifications/:id/result', () =>
        HttpResponse.json({ status: 500, code: 'INTERNAL', reference: 'F9E2-C033' }, { status: 500 }),
      ),
    );
    renderApp('/projects/1/verifications/301', { as: 'developer@example.org' });
    expect(await screen.findByText(ERR.ERR19('F9E2-C033'))).toBeInTheDocument();
  });

  it('points from a merged duplicate to the current suggestion and offers no decision (ADR 0034)', async () => {
    const duplicate = db.suggestions.find((s) => s.id === 201);
    if (duplicate) duplicate.mergedIntoId = 206;
    renderApp('/projects/1/verifications/301', { as: 'tech.lead@example.org' });
    expect(await screen.findByText(I.I12, { exact: false })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Open the current suggestion' })).toHaveAttribute(
      'href',
      '/projects/1/suggestions/206/verify',
    );
    expect(screen.queryByRole('region', { name: 'Decision' })).not.toBeInTheDocument();
  });

  it('offers no Accept for an inconclusive result and says when more runs will not help (I-08)', async () => {
    renderApp('/projects/1/verifications/302', { as: 'tech.lead@example.org' });
    expect(await screen.findByRole('link', { name: 'Verify again' })).toHaveAttribute(
      'href',
      '/projects/1/suggestions/203/verify',
    );
    expect(screen.queryByRole('button', { name: 'Accept' })).not.toBeInTheDocument();
    expect(screen.getByText('0.92x to 1.23x')).toBeInTheDocument();
    expect(
      screen.getByText('More runs will hardly change this. Use a less busy machine or longer runs.'),
    ).toBeInTheDocument();
  });

  it('shows the decision panel without buttons to a developer (SC3, role table 3.3)', async () => {
    renderApp('/projects/1/verifications/301', { as: 'developer@example.org' });
    const panel = await screen.findByRole('region', { name: 'Decision' });
    expect(within(panel).queryByRole('button')).not.toBeInTheDocument();
    expect(within(panel).getByText('A tech lead can accept it.')).toBeInTheDocument();
  });

  it('lets the tech lead accept, then reopen the decision', async () => {
    const user = userEvent.setup();
    renderApp('/projects/1/verifications/301', { as: 'tech.lead@example.org' });
    const panel = await screen.findByRole('region', { name: 'Decision' });
    await user.click(within(panel).getByRole('button', { name: 'Accept' }));
    const dialog = screen.getByRole('dialog', { name: 'Accept this suggestion?' });
    await user.type(within(dialog).getByLabelText('Note (optional)'), 'Clear gain.');
    await user.click(within(dialog).getByRole('button', { name: 'Accept' }));
    expect(
      await screen.findByText('Suggestion accepted. Apply the change in your code or a migration.'),
    ).toBeInTheDocument();
    expect(await within(panel).findByRole('button', { name: 'Reopen' })).toBeInTheDocument();
    expect(db.suggestions.find((s) => s.id === 201)?.status).toBe('ACCEPTED');

    await user.click(within(panel).getByRole('button', { name: 'Reopen' }));
    const confirm = screen.getByRole('dialog', { name: 'Reopen the decision?' });
    await user.click(within(confirm).getByRole('button', { name: 'Reopen' }));
    expect(await within(panel).findByRole('button', { name: 'Accept' })).toBeEnabled();
    expect(db.suggestions.find((s) => s.id === 201)?.status).toBe('VERIFIED');
  });
});

describe('VerificationPage: progress (SCR-08)', () => {
  it('shows a new verification as queued, then lets its author cancel it (C-03, I-07)', async () => {
    const user = userEvent.setup();
    // Answer every poll with the stored state instead of advancing the demo job, so that the new verification stays
    // queued however slowly the test runs; the cancel request still changes the stored state.
    server.use(
      http.get(oneUrl, ({ params }) => {
        const stored = db.verifications.find((x) => x.id === Number(params.id));
        return stored
          ? HttpResponse.json(verification({ ...stored }))
          : new HttpResponse(null, { status: 404 });
      }),
    );
    renderApp('/projects/1/suggestions/206/verify', { as: 'developer@example.org' });
    await user.click(await screen.findByRole('button', { name: 'Start verification' }));
    // the mock answers queuePosition 1: the next job, none ahead (contract)
    expect(
      await screen.findByText(/Waiting for a free worker\. 0 verifications ahead\./),
    ).toBeInTheDocument();
    // The page sets the title in an effect after the queued state is rendered: wait for it, then check the page is
    // still queued at that moment.
    await waitFor(() => expect(document.title).toBe('Verification progress - Query Optimizer'));
    expect(screen.getByText(/Waiting for a free worker\. 0 verifications ahead\./)).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Cancel verification' }));
    const dialog = screen.getByRole('dialog', { name: 'Cancel this verification?' });
    // The safe choice gets the focus (6.5).
    await waitFor(() => expect(within(dialog).getByRole('button', { name: 'Keep running' })).toHaveFocus());
    await user.click(within(dialog).getByRole('button', { name: 'Cancel verification' }));
    expect(await screen.findByText(I.I07)).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Verify again' })).toHaveAttribute(
      'href',
      '/projects/1/suggestions/206/verify',
    );
  });

  it('keeps the verification running when the confirmation is declined', async () => {
    const user = userEvent.setup();
    serve(verification({ status: 'QUEUED', queuePosition: 3 }));
    renderApp('/projects/1/verifications/500', { as: 'developer@example.org' });
    expect(await screen.findByText(/2 verifications ahead\./)).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Cancel verification' }));
    await user.click(screen.getByRole('button', { name: 'Keep running' }));
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(screen.getByText(/2 verifications ahead\./)).toBeInTheDocument();
  });

  it('counts the jobs ahead from the queue position, where 1 is the next job (contract)', async () => {
    serve(verification({ status: 'QUEUED', queuePosition: 2 }));
    renderApp('/projects/1/verifications/500', { as: 'developer@example.org' });
    expect(await screen.findByText(/Waiting for a free worker\. 1 verification ahead\./)).toBeInTheDocument();
  });

  it('shows the current step, the run and the time left of a running verification', async () => {
    serve(verification({ step: 3, run: 6, secondsLeft: 125 }));
    renderApp('/projects/1/verifications/500', { as: 'developer@example.org' });
    expect(await screen.findByText('Step 3 of 4: Running the workload, run 6 of 20')).toBeInTheDocument();
    expect(screen.getByText('About 2 min left')).toBeInTheDocument();
    const bar = screen.getByRole('progressbar', { name: 'Verification progress' });
    const value = Number(bar.getAttribute('aria-valuenow'));
    // Step 3 of 4 lies in the third quarter of the bar.
    expect(value).toBeGreaterThan(50);
    expect(value).toBeLessThan(75);
    const steps = screen.getAllByRole('listitem');
    expect(steps.find((s) => s.getAttribute('aria-current') === 'step')).toHaveTextContent(
      'Run the workload 10 times each way, in random order',
    );
  });

  it('starts with the first step while the worker has not reported one', async () => {
    serve(verification({ step: null, run: null }));
    renderApp('/projects/1/verifications/500', { as: 'developer@example.org' });
    expect(await screen.findByText('Step 1 of 4: Starting a fresh database copy')).toBeInTheDocument();
    expect(screen.queryByText(/Step 0/)).not.toBeInTheDocument();
  });

  it('says less than a minute is left near the end', async () => {
    serve(verification({ step: 3, run: 9, secondsLeft: 20 }));
    renderApp('/projects/1/verifications/500', { as: 'developer@example.org' });
    expect(await screen.findByText('Less than a minute left')).toBeInTheDocument();
  });

  it('hides "Cancel verification" from a developer for someone else\'s verification', async () => {
    serve(verification({ step: 1, requestedBy: 'D. B.' }));
    renderApp('/projects/1/verifications/500', { as: 'developer@example.org' });
    expect(await screen.findByRole('progressbar')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Cancel verification' })).not.toBeInTheDocument();
  });

  it('shows "Cancel verification" to a tech lead for any queued verification', async () => {
    serve(verification({ status: 'QUEUED', queuePosition: 1, requestedBy: 'D. B.' }));
    renderApp('/projects/1/verifications/500', { as: 'tech.lead@example.org' });
    expect(await screen.findByRole('button', { name: 'Cancel verification' })).toBeInTheDocument();
  });

  it('offers no "Cancel verification" once the verification runs (ADR 0021: queued jobs only)', async () => {
    serve(verification({ step: 1 }));
    renderApp('/projects/1/verifications/500', { as: 'tech.lead@example.org' });
    expect(await screen.findByRole('progressbar')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Cancel verification' })).not.toBeInTheDocument();
  });

  it('sends PATCH with the status CANCELLED', async () => {
    const user = userEvent.setup();
    const bodies: unknown[] = [];
    let current = verification({ status: 'QUEUED', queuePosition: 1 });
    server.use(
      http.get(oneUrl, () => HttpResponse.json(current)),
      http.patch(oneUrl, async ({ request }) => {
        bodies.push(await request.json());
        current = { ...current, status: 'CANCELLED', queuePosition: null };
        return HttpResponse.json(current);
      }),
    );
    renderApp('/projects/1/verifications/500', { as: 'developer@example.org' });
    await user.click(await screen.findByRole('button', { name: 'Cancel verification' }));
    const dialog = screen.getByRole('dialog', { name: 'Cancel this verification?' });
    await user.click(within(dialog).getByRole('button', { name: 'Cancel verification' }));
    expect(await screen.findByText(I.I07)).toBeInTheDocument();
    expect(bodies).toEqual([{ status: 'CANCELLED' }]);
  });

  it('tells the user when the verification started before the cancel arrived (409) and reloads it', async () => {
    const user = userEvent.setup();
    let current = verification({ status: 'QUEUED', queuePosition: 1 });
    server.use(
      http.get(oneUrl, () => HttpResponse.json(current)),
      http.patch(oneUrl, () => {
        current = { ...current, status: 'RUNNING', queuePosition: null, step: 1 };
        return HttpResponse.json(
          { status: 409, code: 'VERIFICATION_NOT_CANCELLABLE' },
          { status: 409, headers: { 'Content-Type': 'application/problem+json' } },
        );
      }),
    );
    renderApp('/projects/1/verifications/500', { as: 'developer@example.org' });
    await user.click(await screen.findByRole('button', { name: 'Cancel verification' }));
    const dialog = screen.getByRole('dialog', { name: 'Cancel this verification?' });
    await user.click(within(dialog).getByRole('button', { name: 'Cancel verification' }));
    expect(await screen.findByText(ERR.ERR_NOT_CANCELLABLE)).toBeInTheDocument();
    await waitFor(() =>
      expect(screen.queryByRole('button', { name: 'Cancel verification' })).not.toBeInTheDocument(),
    );
    expect(screen.getByRole('progressbar')).toBeInTheDocument();
  });

  it('shows ERR-10 with "Try again" for a failed verification', async () => {
    renderApp('/projects/1/verifications/305', { as: 'developer@example.org' });
    const failure = db.verifications.find((v) => v.id === 305)!.failureReason!;
    expect(await screen.findByText(ERR.ERR10(failure))).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Try again' })).toHaveAttribute(
      'href',
      '/projects/1/suggestions/202/verify',
    );
    expect(screen.getByRole('link', { name: 'Back to problem' })).toHaveAttribute(
      'href',
      '/projects/1/problems/101',
    );
  });

  it('shows ERR-12 for a verification the platform refused to start', async () => {
    serve(verification({ status: 'REFUSED', failureReason: 'the workload is empty' }));
    renderApp('/projects/1/verifications/500', { as: 'developer@example.org' });
    expect(await screen.findByText(ERR.ERR12('the workload is empty'))).toBeInTheDocument();
  });

  it('shows "Page not found" for an unknown verification', async () => {
    renderApp('/projects/1/verifications/999', { as: 'developer@example.org' });
    expect(await screen.findByRole('heading', { level: 1, name: 'Page not found' })).toBeInTheDocument();
  });
});
