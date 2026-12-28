import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import { db } from '@/mocks/db';
import { server } from '@/mocks/server';
import type { PullRequest } from '@/shared/api';
import { E, ERR, PR } from '@/shared/config/messages';
import { renderApp } from '@/test/render';

const DEVELOPER = 'developer@example.org';

function plan(...suggestionIds: number[]) {
  for (const suggestionId of suggestionIds)
    db.fixPlan.push({
      id: suggestionId + 1000,
      projectId: 1,
      problemId: db.suggestions.find((s) => s.id === suggestionId)!.problemId,
      suggestionId,
      addedAt: new Date().toISOString(),
      codeChangedAt: null,
    });
}

const block = (name: string) => screen.findByRole('region', { name });
const fixOf = (suggestionId: number) => db.fixPlan.find((f) => f.suggestionId === suggestionId);

describe('FixPlanPage (SCR-19, ADR 0091, ADR 0107)', () => {
  it('starts empty and leads to the problems', async () => {
    renderApp('/projects/1/fix-plan', { as: DEVELOPER });
    expect(await screen.findByText(E.E10)).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Open problems' })).toHaveAttribute(
      'href',
      '/projects/1/problems',
    );
  });

  it('gets a fix from the problem, where the same place then leads to the plan', async () => {
    const user = userEvent.setup();
    renderApp('/projects/1/problems/101', { as: DEVELOPER });
    await user.click(await screen.findByRole('button', { name: 'Add to plan' }));
    expect(await screen.findByText('In the plan')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Add to plan' })).not.toBeInTheDocument();
    const pane = screen.getByRole('complementary', { name: /^Details/ });
    await user.click(within(pane).getByRole('link', { name: 'Open Fix plan' }));
    expect(await screen.findByRole('heading', { level: 1, name: 'Fix plan' })).toBeInTheDocument();
    // its test had already shown a gain, so nothing waits for a test or a decision
    const change = await block('Change the code');
    expect(within(change).getByRole('link', { name: 'Load visits in batches' })).toBeInTheDocument();
  });

  it('starts the test of an untested fix by itself when it is added', async () => {
    const user = userEvent.setup();
    renderApp('/projects/1/problems/105', { as: DEVELOPER });
    await user.click(await screen.findByRole('button', { name: 'Add to plan' }));
    await waitFor(() =>
      expect(db.verifications.at(-1)).toMatchObject({ suggestionId: 206, repetitions: 10 }),
    );
    expect(await screen.findByRole('progressbar')).toBeInTheDocument();
  });

  it('takes a fix out of the plan again on the problem', async () => {
    const user = userEvent.setup();
    plan(201);
    renderApp('/projects/1/problems/101', { as: DEVELOPER });
    await user.click(await screen.findByRole('button', { name: 'Take out' }));
    expect(await screen.findByRole('button', { name: 'Add to plan' })).toBeInTheDocument();
    expect(db.fixPlan).toHaveLength(0);
  });

  it('names the reason when a test cannot start', async () => {
    const user = userEvent.setup();
    server.use(
      http.post('*/api/v1/suggestions/:id/verifications', () =>
        HttpResponse.json({ code: 'NO_WORKLOAD', status: 422 }, { status: 422 }),
      ),
    );
    plan(202);
    renderApp('/projects/1/fix-plan', { as: DEVELOPER });
    await user.click(await screen.findByRole('button', { name: 'Test again' }));
    expect(await screen.findByText(ERR.ERR07, { exact: false })).toBeInTheDocument();
  });

  it('says once that there is no database copy to test on', async () => {
    db.projects.find((p) => p.id === 1)!.hasSnapshot = false;
    plan(202, 206);
    renderApp('/projects/1/fix-plan', { as: DEVELOPER });
    expect(await screen.findByRole('link', { name: 'Add a database copy' })).toHaveAttribute(
      'href',
      '/projects/1/settings/database-copies',
    );
    expect(screen.queryByRole('button', { name: 'Test again' })).not.toBeInTheDocument();
  });

  it('gives the text for Claude Code or the change, and asks before the live check', async () => {
    const user = userEvent.setup();
    plan(201);
    renderApp('/projects/1/fix-plan', { as: DEVELOPER });
    const code = await block('Change the code');
    expect(within(code).getByLabelText('Text for Claude Code')).toHaveTextContent(
      'Fix 1201: Load visits in batches',
    );
    await user.click(within(code).getByRole('button', { name: 'Copy 1 fix for Claude Code' }));
    expect(await navigator.clipboard.readText()).toContain('Fix 1201');
    await user.click(within(code).getByRole('radio', { name: 'By hand' }));
    // closed in the row, open in "By hand"
    expect(within(code).getAllByText('@BatchSize(size = 20) on Pet.visits')).toHaveLength(2);

    await user.click(within(code).getByRole('button', { name: 'Check live' }));
    const dialog = screen.getByRole('dialog', { name: 'Is the new code running with this fix?' });
    await user.click(within(dialog).getByRole('button', { name: 'Not yet' }));
    expect(fixOf(201)!.codeChangedAt).toBeNull();
    await user.click(within(code).getByRole('button', { name: 'Check live' }));
    await user.click(screen.getByRole('button', { name: 'Yes, check live' }));
    expect(await block('Check live')).toHaveTextContent('/owners');
    expect(fixOf(201)!.codeChangedAt).not.toBeNull();
  });

  it('takes "Check live" back', async () => {
    const user = userEvent.setup();
    plan(201);
    fixOf(201)!.codeChangedAt = new Date().toISOString();
    renderApp('/projects/1/fix-plan', { as: DEVELOPER });
    await user.click(await screen.findByRole('button', { name: 'Not in the code yet' }));
    await block('Change the code');
    expect(fixOf(201)!.codeChangedAt).toBeNull();
  });

  it('asks once for the address of the application and then links the page to open', async () => {
    const user = userEvent.setup();
    plan(201);
    fixOf(201)!.codeChangedAt = new Date().toISOString();
    renderApp('/projects/1/fix-plan', { as: DEVELOPER });
    const live = await block('Check live');
    const field = within(live).getByLabelText('Where does your application run?');
    await user.type(field, 'localhost:8080');
    await user.click(within(live).getByRole('button', { name: 'Save' }));
    expect(await within(live).findByText('Start with http:// or https://')).toBeInTheDocument();
    await user.clear(field);
    await user.type(field, 'http://localhost:8080/');
    await user.click(within(live).getByRole('button', { name: 'Save' }));
    expect(await within(live).findByRole('link', { name: 'Open page' })).toHaveAttribute(
      'href',
      'http://localhost:8080/owners',
    );
  });

  it('moves a fix that works live to the page Fixed, which the menu counts', async () => {
    plan(204);
    fixOf(204)!.codeChangedAt = new Date(Date.now() - 60_000).toISOString();
    renderApp('/projects/1/fix-plan', { as: DEVELOPER });
    expect(await screen.findByText(E.E10)).toBeInTheDocument();
    const user = userEvent.setup();
    const gone = db.problems.filter((p) => p.projectId === 1 && p.status === 'NOT_DETECTED').length;
    const menu = screen.getByRole('navigation', { name: 'Sections' });
    await waitFor(() =>
      expect(within(menu).getByRole('link', { name: 'Fixed' })).toHaveTextContent(`Fixed${gone + 1}`),
    );
    await user.click(within(menu).getByRole('link', { name: 'Fixed' }));
    const table = await screen.findByRole('table', { name: 'Fixed problems, newest first' });
    const title = db.suggestions.find((s) => s.id === 204)!.title;
    expect(within(table).getAllByRole('row')).toHaveLength(gone + 2);
    expect(table).toHaveTextContent(title);
    // the problem opens alone and leads back
    await user.click(within(table).getAllByRole('link')[0]!);
    expect(await within(screen.getByRole('main')).findByRole('link', { name: 'Fixed' })).toBeInTheDocument();
  });

  it('takes a problem that has only advice straight to the code', async () => {
    const user = userEvent.setup();
    db.suggestions = db.suggestions.filter((s) => s.problemId !== 101);
    renderApp('/projects/1/problems/101', { as: DEVELOPER });
    await user.click(await screen.findByRole('button', { name: 'Add to plan' }));
    const pane = screen.getByRole('complementary', { name: /^Details/ });
    await user.click(await within(pane).findByRole('link', { name: 'Open Fix plan' }));
    const code = await block('Change the code');
    expect(within(code).getByText("Can't be tested")).toBeInTheDocument();
  });

  it('removes a fix and brings it back', async () => {
    const user = userEvent.setup();
    plan(201, 204);
    renderApp('/projects/1/fix-plan', { as: DEVELOPER });
    await user.click(await screen.findByRole('button', { name: 'Remove from plan: Load visits in batches' }));
    await waitFor(() => expect(db.fixPlan).toHaveLength(1));
    await user.click(await screen.findByRole('button', { name: 'Undo' }));
    await waitFor(() => expect(db.fixPlan).toHaveLength(2));
  });

  it('asks before it removes a fix from the live check', async () => {
    const user = userEvent.setup();
    plan(201);
    fixOf(201)!.codeChangedAt = new Date().toISOString();
    renderApp('/projects/1/fix-plan', { as: DEVELOPER });
    await user.click(await screen.findByRole('button', { name: 'Remove from plan: Load visits in batches' }));
    const dialog = screen.getByRole('dialog', { name: 'Stop checking this fix?' });
    await user.click(within(dialog).getByRole('button', { name: 'Keep' }));
    expect(db.fixPlan).toHaveLength(1);
    await user.click(screen.getByRole('button', { name: 'Remove from plan: Load visits in batches' }));
    await user.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Remove from plan' }));
    await waitFor(() => expect(db.fixPlan).toHaveLength(0));
  });

  describe('pull request (ADR 0092)', () => {
    const connected = () => {
      db.repositories[1] = {
        repository: 'example/petclinic',
        baseBranch: 'main',
        workflowFound: true,
        canBeConnected: true,
        appRegistered: false,
      };
    };
    const pullRequest = (change: Partial<PullRequest>) => {
      db.pullRequests[1] = {
        looks: -100,
        pullRequest: {
          status: 'OPEN',
          failure: null,
          checks: 'PASSED',
          number: 12,
          url: 'https://github.com/example/petclinic/pull/12',
          startedAt: new Date().toISOString(),
          fixIds: [1204],
          ...change,
        },
      };
    };

    it('starts Claude Code in GitHub for the ticked fixes only', async () => {
      const user = userEvent.setup();
      connected();
      plan(201, 204);
      renderApp('/projects/1/fix-plan', { as: DEVELOPER });
      const code = await block('Change the code');
      expect(within(code).getByRole('button', { name: 'Create pull request with 2 fixes' })).toBeEnabled();
      await user.click(within(code).getByRole('checkbox', { name: 'Select: Load visits in batches' }));
      await user.click(within(code).getByRole('button', { name: 'Create pull request with 1 fix' }));
      const running = await block('Claude Code is changing the code');
      expect(within(running).getByRole('link', { name: 'Open in GitHub' })).toBeInTheDocument();
      expect(db.pullRequests[1]!.pullRequest.fixIds).toEqual([1204]);
    });

    it('takes an untested fix into the code and says that it is not tested (ADR 0110)', async () => {
      const user = userEvent.setup();
      connected();
      plan(201, 206);
      renderApp('/projects/1/fix-plan', { as: DEVELOPER });
      const code = await block('Change the code');
      expect(within(code).getByRole('button', { name: 'Test first' })).toBeInTheDocument();
      expect(within(code).getByText('Not tested')).toBeInTheDocument();
      expect(code).toHaveTextContent('1 fix is not tested. The pull request will say so.');
      await user.click(within(code).getByRole('button', { name: 'Create pull request with 2 fixes' }));
      await block('Claude Code is changing the code');
      expect(db.pullRequests[1]!.pullRequest.fixIds).toEqual([1201, 1206]);
    });

    it('leaves the connection to the owner while no repository is connected', async () => {
      const user = userEvent.setup();
      plan(204);
      renderApp('/projects/1/fix-plan', { as: DEVELOPER });
      const code = await block('Change the code');
      await user.click(within(code).getByRole('radio', { name: 'Pull request' }));
      expect(within(code).getByText('GitHub is not connected')).toBeInTheDocument();
      expect(within(code).getByText('Ask the owner of the project.')).toBeInTheDocument();
      expect(within(code).queryByRole('button', { name: /Create pull request/ })).not.toBeInTheDocument();
    });

    it('shows the open pull request and its checks', async () => {
      connected();
      plan(204);
      pullRequest({});
      renderApp('/projects/1/fix-plan', { as: DEVELOPER });
      const open = await block('Pull request #12');
      expect(open).toHaveTextContent('Checks passed');
      expect(within(open).getByRole('link', { name: 'Open in GitHub' })).toHaveAttribute(
        'href',
        'https://github.com/example/petclinic/pull/12',
      );
      expect(within(open).queryByRole('button', { name: /Remove from plan/ })).not.toBeInTheDocument();
    });

    it('says why it failed and lets the user try again', async () => {
      connected();
      plan(204);
      pullRequest({ status: 'FAILED', failure: 'RUN_FAILED', number: null });
      renderApp('/projects/1/fix-plan', { as: DEVELOPER });
      expect(await screen.findByText(PR.FAILURE.RUN_FAILED)).toBeInTheDocument();
      expect(screen.getByRole('button', { name: 'Create pull request with 1 fix' })).toBeEnabled();
    });

    it('offers the fixes again after the pull request was closed', async () => {
      connected();
      plan(204);
      pullRequest({ status: 'CLOSED' });
      renderApp('/projects/1/fix-plan', { as: DEVELOPER });
      expect(await screen.findByText(PR.CLOSED(12))).toBeInTheDocument();
      expect(screen.getByRole('button', { name: 'Create pull request with 1 fix' })).toBeEnabled();
    });
  });
});
