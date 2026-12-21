import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { delay, http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import { db } from '@/mocks/db';
import { server } from '@/mocks/server';
import { E, ERR } from '@/shared/config/messages';
import { renderApp } from '@/test/render';

const listUrl = '*/api/v1/projects/:projectId/verifications';

describe('VerificationsPage (SCR-11)', () => {
  it('lists the verifications newest first, with counts by result above', async () => {
    renderApp('/projects/1/verifications', { as: 'developer@example.org' });
    const table = await screen.findByRole('table', { name: 'Verifications' });
    const titles = within(table)
      .getAllByRole('row')
      .slice(1)
      .map((r) => within(r).getAllByRole('link')[0]?.textContent);
    const expected = db.verifications
      .filter((v) => v.projectId === 1)
      .sort((a, b) => b.requestedAt.localeCompare(a.requestedAt))
      .map((v) => v.suggestionTitle);
    expect(titles).toEqual(expected);
    const improves = db.verifications.filter((v) => v.projectId === 1 && v.verdict === 'IMPROVES').length;
    const tiles = screen.getByRole('list', { name: 'Verifications by result' });
    expect(within(tiles).getByText('Improves').previousSibling).toHaveTextContent(String(improves));
  });

  it('shows the typical duration before and after, the speedup, and why a failed one failed (ADR 0062)', async () => {
    renderApp('/projects/1/verifications', { as: 'developer@example.org' });
    const improved = (await screen.findByRole('link', { name: 'Load visits in batches' })).closest('tr')!;
    expect(
      within(improved).getByRole('img', { name: 'Typical duration 14.2 ms before, 3.1 ms after' }),
    ).toBeInTheDocument();
    expect(within(improved).getByText('4.6×')).toBeInTheDocument();
    const failed = screen.getByRole('link', { name: 'Fetch visits with a join' }).closest('tr')!;
    expect(within(failed).getByRole('link', { name: 'Why it failed' })).toHaveAttribute(
      'href',
      '/projects/1/verifications/305',
    );
  });

  it('opens a verification when its row is clicked', async () => {
    const user = userEvent.setup();
    renderApp('/projects/1/verifications', { as: 'developer@example.org' });
    const row = (await screen.findByRole('link', { name: 'Fetch visits with a join' })).closest('tr')!;
    await user.click(within(row).getByText(/D\. K\./));
    expect(await screen.findByText('Verification failed')).toBeInTheDocument();
    expect(window.location.pathname).toBe('/projects/1/verifications/305');
  });

  it('shows E-07 with a way to the suggestions for a project without verifications', async () => {
    renderApp('/projects/2/verifications', { as: 'developer@example.org' });
    expect(await screen.findByText(E.E07)).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Go to suggestions' })).toHaveAttribute(
      'href',
      '/projects/2/suggestions',
    );
  });

  it('shows skeleton rows while loading and ERR-11 when loading fails', async () => {
    server.use(
      http.get(listUrl, async () => {
        await delay(600);
        return HttpResponse.json({ status: 500, code: 'INTERNAL' }, { status: 500 });
      }),
    );
    renderApp('/projects/1/verifications', { as: 'developer@example.org' });
    expect(await screen.findByText('Loading verifications')).toBeInTheDocument();
    expect(await screen.findByText(ERR.ERR11('verifications'))).toBeInTheDocument();
  });
});
