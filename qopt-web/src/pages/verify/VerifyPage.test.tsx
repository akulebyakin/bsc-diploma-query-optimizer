import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import { db } from '@/mocks/db';
import { server } from '@/mocks/server';
import { ERR, V } from '@/shared/config/messages';
import { renderApp } from '@/test/render';

const startUrl = '*/api/v1/suggestions/:id/verifications';

async function openVerify(email = 'developer@example.org', suggestionId = 206, projectId = 1) {
  const user = userEvent.setup();
  renderApp(`/projects/${projectId}/suggestions/${suggestionId}/verify`, { as: email });
  expect(await screen.findByRole('heading', { level: 1, name: 'Verify suggestion' })).toBeInTheDocument();
  return user;
}

describe('VerifyPage (SCR-07, SC2.3, SC2.4)', () => {
  it('shows the change and preselects the first workload, the only copy and 10 runs', async () => {
    await openVerify();
    expect(
      await screen.findByRole('heading', { level: 2, name: 'Add an index on visits.pet_id' }),
    ).toBeInTheDocument();
    const workload = screen.getByLabelText<HTMLSelectElement>('Workload');
    expect(workload.value).toMatch(/\|24h$/);
    expect(screen.getByLabelText<HTMLSelectElement>('Database copy').value).toBe('1');
    expect(screen.getByRole('spinbutton', { name: 'Runs per variant' })).toHaveValue('10');
    const crumbs = screen.getByRole('navigation', { name: 'Breadcrumb' });
    expect(within(crumbs).getByRole('link', { name: 'Search without an index: visits' })).toHaveAttribute(
      'href',
      '/projects/1/problems/105',
    );
  });

  it('shows ERR-19 with the reference when the suggestion fails to load (E2E-4)', async () => {
    server.use(
      http.get('*/api/v1/suggestions/:id', () =>
        HttpResponse.json({ status: 500, code: 'INTERNAL', reference: 'F9E2-C033' }, { status: 500 }),
      ),
    );
    await openVerify();
    expect(await screen.findByText(ERR.ERR19('F9E2-C033'))).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Try again' })).toBeInTheDocument();
  });

  it('shows ERR-19 when the verification options fail to load (E2E-4)', async () => {
    server.use(
      http.get('*/api/v1/suggestions/:id/verification-options', () =>
        HttpResponse.json({ status: 500, code: 'INTERNAL', reference: 'AB12-CD34' }, { status: 500 }),
      ),
    );
    await openVerify();
    expect(await screen.findByText(ERR.ERR19('AB12-CD34'))).toBeInTheDocument();
  });

  it('updates "What happens" with the number of runs', async () => {
    const user = await openVerify();
    const card = await screen.findByRole('region', { name: 'What happens' });
    expect(card).toHaveTextContent('10');
    await user.click(screen.getByRole('button', { name: 'More runs' }));
    expect(screen.getByRole('spinbutton', { name: 'Runs per variant' })).toHaveValue('11');
    expect(card).toHaveTextContent('11');
  });

  it('keeps the runs between 10 and 50 with the stepper buttons', async () => {
    const user = await openVerify();
    const runs = await screen.findByRole('spinbutton', { name: 'Runs per variant' });
    expect(screen.getByRole('button', { name: 'Fewer runs' })).toBeDisabled();
    await user.clear(runs);
    await user.type(runs, '50');
    expect(screen.getByRole('button', { name: 'More runs' })).toBeDisabled();
    await user.click(screen.getByRole('button', { name: 'Fewer runs' }));
    expect(runs).toHaveValue('49');
  });

  it.each([
    ['', V.V07],
    ['5', V.V08],
    ['51', V.V08],
    ['1.5', V.V08],
  ])('rejects runs "%s" with the message of the specification', async (value, message) => {
    const sent: unknown[] = [];
    server.use(
      http.post(startUrl, ({ request }) => {
        sent.push(request);
        return HttpResponse.json({}, { status: 500 });
      }),
    );
    const user = await openVerify();
    const runs = await screen.findByRole('spinbutton', { name: 'Runs per variant' });
    await user.clear(runs);
    if (value) await user.type(runs, value);
    await user.click(screen.getByRole('button', { name: 'Start verification' }));
    expect(await screen.findByText(message)).toBeInTheDocument();
    expect(runs).toHaveAttribute('aria-invalid', 'true');
    expect(sent).toHaveLength(0);
  });

  it('starts the verification and opens its progress', async () => {
    const user = await openVerify();
    await user.click(await screen.findByRole('button', { name: 'Start verification' }));
    expect(
      await screen.findByRole('heading', { level: 1, name: 'Add an index on visits.pet_id' }),
    ).toBeInTheDocument();
    const started = db.verifications.find((v) => v.suggestionId === 206);
    expect(started?.repetitions).toBe(10);
    expect(window.location.pathname).toBe(`/projects/1/verifications/${started?.id}`);
  });

  it('shows ERR-07 under the workload when it has no recorded requests', async () => {
    const user = await openVerify();
    const workload = await screen.findByLabelText<HTMLSelectElement>('Workload');
    const lastHour = Array.from(workload.options).find((o) => o.value.endsWith('|1h'))!;
    await user.selectOptions(workload, lastHour.value);
    await user.click(screen.getByRole('button', { name: 'Start verification' }));
    expect(await screen.findByText(ERR.ERR07)).toBeInTheDocument();
    await waitFor(() => expect(workload).toHaveFocus());
  });

  it('shows ERR-06 with a link when the suggestion is already being verified', async () => {
    server.use(
      http.post(startUrl, () =>
        HttpResponse.json(
          { status: 409, code: 'VERIFICATION_RUNNING', runningVerificationId: 777 },
          { status: 409 },
        ),
      ),
    );
    const user = await openVerify();
    await user.click(await screen.findByRole('button', { name: 'Start verification' }));
    expect(await screen.findByRole('alert')).toHaveTextContent(ERR.ERR06);
    expect(screen.getByRole('link', { name: 'Open the running verification' })).toHaveAttribute(
      'href',
      '/projects/1/verifications/777',
    );
  });

  it.each([
    [403, 'FORBIDDEN', ERR.ERR08],
    [422, 'NO_SNAPSHOT', ERR.ERR05],
    [500, 'INTERNAL', ERR.ERR19('9C1D-0042')],
  ])('shows the right banner for %s %s', async (status, code, text) => {
    server.use(
      http.post(startUrl, () => HttpResponse.json({ status, code, reference: '9C1D-0042' }, { status })),
    );
    const user = await openVerify();
    await user.click(await screen.findByRole('button', { name: 'Start verification' }));
    expect(await screen.findByRole('alert')).toHaveTextContent(text);
  });

  it('shows ERR-13 when the platform cannot be reached', async () => {
    server.use(http.post(startUrl, () => HttpResponse.error()));
    const user = await openVerify();
    const start = await screen.findByRole('button', { name: 'Start verification' });
    await user.click(start);
    // In the form, next to the input that is kept; the shell shows the same text as its connection banner.
    expect(await within(start.closest('form')!).findByRole('alert')).toHaveTextContent(ERR.ERR13);
  });

  it('shows ERR-05 instead of the form when the project has no database copy', async () => {
    await openVerify('developer@example.org', 208, 2);
    expect(await screen.findByText(ERR.ERR05)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Start verification' })).not.toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Add database copy' })).not.toBeInTheDocument();
  });

  it('offers a DBA to add a database copy from ERR-05', async () => {
    await openVerify('dba@example.org', 208, 2);
    expect(await screen.findByRole('link', { name: 'Add database copy' })).toHaveAttribute(
      'href',
      '/projects/2/settings/database-copies',
    );
  });

  it('asks for a database copy when there are several and none is chosen (V-09)', async () => {
    db.snapshots[1] = [
      ...(db.snapshots[1] ?? []),
      { ...db.snapshots[1]![0]!, id: 2, fileName: 'second.dump' },
    ];
    const user = await openVerify();
    expect(await screen.findByLabelText('Database copy')).toHaveValue('');
    await user.click(screen.getByRole('button', { name: 'Start verification' }));
    expect(await screen.findByText(V.V09)).toBeInTheDocument();
  });

  it('is closed to an administrator, who has no role that may verify', async () => {
    renderApp('/projects/1/suggestions/206/verify', { as: 'admin@example.org' });
    expect(await screen.findByRole('heading', { level: 1, name: 'Access denied' })).toBeInTheDocument();
  });

  describe('scenario (ADR 0042)', () => {
    it('stores an edited scenario as version 1, selects it and starts with its runs', async () => {
      const user = await openVerify('developer@example.org', 201);
      await user.click(await screen.findByRole('button', { name: 'Edit scenario' }));
      const editor = screen.getByRole('textbox', { name: 'Scenario document (JSON)' });
      await waitFor(() => expect((editor as HTMLTextAreaElement).value).toContain('"measuredRuns": 10'));
      const edited = (editor as HTMLTextAreaElement).value.replace(
        '"measuredRuns": 10',
        '"measuredRuns": 20',
      );
      await user.clear(editor);
      await user.click(editor);
      await user.paste(edited);
      await user.type(screen.getByRole('textbox', { name: 'Name (optional)' }), 'twenty runs');
      await user.click(screen.getByRole('button', { name: 'Save as new version' }));

      await waitFor(() => expect(screen.queryByRole('region', { name: 'Scenario editor' })).toBeNull());
      expect(screen.getByLabelText<HTMLSelectElement>('Scenario').selectedOptions[0]?.textContent).toMatch(
        /^Version 1: twenty runs/,
      );
      expect(screen.getByText('Runs per variant: 20 (from version 1)')).toBeInTheDocument();
      expect(screen.queryByRole('spinbutton', { name: 'Runs per variant' })).toBeNull();

      await user.click(screen.getByRole('button', { name: 'Start verification' }));
      await waitFor(() => expect(db.verifications.at(-1)?.repetitions).toBe(20));
    });

    it('lists the messages of a refused document and keeps the editor open', async () => {
      const user = await openVerify('developer@example.org', 201);
      await user.click(await screen.findByRole('button', { name: 'Edit scenario' }));
      const editor = screen.getByRole('textbox', { name: 'Scenario document (JSON)' });
      await user.clear(editor);
      await user.click(editor);
      await user.paste('{"schemaVersion": 2}');
      await user.click(screen.getByRole('button', { name: 'Save as new version' }));
      expect(await screen.findByText('schemaVersion: must be 1')).toBeInTheDocument();
      await user.clear(editor);
      await user.type(editor, 'not json');
      await user.click(screen.getByRole('button', { name: 'Save as new version' }));
      expect(await screen.findByText('The document is not valid JSON.')).toBeInTheDocument();
      expect(db.scenarios[201]).toBeUndefined();
    });

    it('says how to get a draft when the suggestion was never verified', async () => {
      const user = await openVerify();
      await user.click(await screen.findByRole('button', { name: 'Edit scenario' }));
      expect(screen.getByText(/No draft yet/)).toBeInTheDocument();
    });
  });
});
