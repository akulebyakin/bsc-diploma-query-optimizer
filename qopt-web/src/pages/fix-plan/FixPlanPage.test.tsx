import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import { db } from '@/mocks/db';
import { server } from '@/mocks/server';
import type { PullRequest } from '@/shared/api';
import { E, ERR, I, PR } from '@/shared/config/messages';
import { renderApp } from '@/test/render';

const LEAD = 'tech.lead@example.org';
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

const next = (name: string) => screen.findByRole('region', { name });

describe('FixPlanPage (SCR-19, ADR 0091)', () => {
  it('starts empty and leads to the problems', async () => {
    renderApp('/projects/1/fix-plan', { as: DEVELOPER });
    expect(await screen.findByText(E.E10)).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Open problems' })).toHaveAttribute(
      'href',
      '/projects/1/problems',
    );
  });

  it('gets a fix from the problem panel, where the button then leads to the plan', async () => {
    const user = userEvent.setup();
    renderApp('/projects/1/problems/101', { as: DEVELOPER });
    await user.click(await screen.findByRole('button', { name: 'Add to plan: Load visits in batches' }));
    await user.click(await screen.findByRole('link', { name: 'In plan: Load visits in batches' }));
    expect(await screen.findByRole('heading', { level: 1, name: 'Fix plan' })).toBeInTheDocument();
    expect(screen.getByText('1 fix for 1 problem')).toBeInTheDocument();
  });

  it('starts one test per fix', async () => {
    const user = userEvent.setup();
    plan(202);
    renderApp('/projects/1/fix-plan', { as: DEVELOPER });
    await user.click(await screen.findByRole('button', { name: 'Test 1 fix' }));
    await next('Testing 1 fix');
    expect(db.verifications.at(-1)).toMatchObject({ suggestionId: 202, repetitions: 10 });
  });

  it('names the fix and the reason when a test cannot start', async () => {
    const user = userEvent.setup();
    server.use(
      http.post('*/api/v1/suggestions/:id/verifications', () =>
        HttpResponse.json({ code: 'NO_WORKLOAD', status: 422 }, { status: 422 }),
      ),
    );
    plan(202);
    renderApp('/projects/1/fix-plan', { as: DEVELOPER });
    await user.click(await screen.findByRole('button', { name: 'Test 1 fix' }));
    expect(await screen.findByText(ERR.ERR07, { exact: false })).toHaveTextContent(
      'Fetch visits with a join:',
    );
  });

  it('says why a test is not possible', async () => {
    db.projects.find((p) => p.id === 1)!.hasSnapshot = false;
    plan(202);
    renderApp('/projects/1/fix-plan', { as: DEVELOPER });
    expect(await screen.findByText(I.I19)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Test 1 fix' })).toBeDisabled();
  });

  it('lets a tech lead accept, then gives the text for Claude Code and checks the changed code live', async () => {
    const user = userEvent.setup();
    plan(201);
    renderApp('/projects/1/fix-plan', { as: LEAD });
    await user.click(await screen.findByRole('button', { name: 'Accept 1 fix' }));
    const code = await next('Change the code');
    expect(db.suggestions.find((s) => s.id === 201)!.status).toBe('ACCEPTED');
    expect(within(code).getByLabelText('Text for Claude Code')).toHaveTextContent(
      'Fix 1201: Load visits in batches',
    );
    await user.click(within(code).getByRole('button', { name: 'Copy for Claude Code' }));
    expect(await navigator.clipboard.readText()).toContain('Fix 1201');
    await user.click(within(code).getByRole('radio', { name: 'By hand' }));
    expect(within(code).getByText('@BatchSize(size = 20) on Pet.visits')).toBeInTheDocument();
    await user.click(within(code).getByRole('button', { name: 'Code is changed' }));
    expect(await next('Waiting for new requests')).toHaveTextContent('GET /owners');
  });

  it('tells a developer that a tech lead is next', async () => {
    plan(201);
    renderApp('/projects/1/fix-plan', { as: DEVELOPER });
    await next('Waiting for a tech lead');
    expect(screen.queryByRole('button', { name: /Accept/ })).not.toBeInTheDocument();
  });

  it('shows the queries before and after once the new requests are there', async () => {
    plan(204);
    db.fixPlan[0]!.codeChangedAt = new Date(Date.now() - 60_000).toISOString();
    renderApp('/projects/1/fix-plan', { as: DEVELOPER });
    await next('1 fix is in the code');
    const card = await next('Queries per request');
    expect(within(card).getByText('Before')).toBeInTheDocument();
    expect(within(card).getByText('After')).toBeInTheDocument();
    expect(screen.getByText('Works live')).toBeInTheDocument();
  });

  it('takes a problem that has only advice straight to the code', async () => {
    const user = userEvent.setup();
    db.suggestions = db.suggestions.filter((s) => s.problemId !== 101);
    renderApp('/projects/1/problems/101', { as: DEVELOPER });
    await user.click(await screen.findByRole('button', { name: 'Add to plan: Same query repeated: visits' }));
    await user.click(await screen.findByRole('link', { name: 'In plan: Same query repeated: visits' }));
    await next('Change the code');
    expect(screen.getByText('Cannot be tested')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Code is changed' }));
    await next('Waiting for new requests');
  });

  it('removes a fix', async () => {
    const user = userEvent.setup();
    plan(201);
    renderApp('/projects/1/fix-plan', { as: DEVELOPER });
    await user.click(await screen.findByRole('button', { name: 'Remove from plan: Load visits in batches' }));
    await waitFor(() => expect(db.fixPlan).toHaveLength(0));
    expect(await screen.findByText(E.E10)).toBeInTheDocument();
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

    it('starts Claude Code in GitHub for the accepted fixes', async () => {
      const user = userEvent.setup();
      connected();
      plan(204);
      renderApp('/projects/1/fix-plan', { as: DEVELOPER });
      const code = await next('Change the code');
      expect(within(code).getByText('example/petclinic')).toBeInTheDocument();
      await user.click(within(code).getByRole('button', { name: 'Create pull request' }));
      const running = await next('Claude Code changes the code for 1 fix');
      expect(within(running).getByRole('link', { name: 'Open in GitHub' })).toBeInTheDocument();
      expect(screen.queryByRole('region', { name: 'Change the code' })).not.toBeInTheDocument();
      expect(db.pullRequests[1]!.pullRequest.fixIds).toEqual([1204]);
    });

    it('leads the owner to the settings while no repository is connected', async () => {
      const user = userEvent.setup();
      plan(204);
      renderApp('/projects/1/fix-plan', { as: DEVELOPER });
      const code = await next('Change the code');
      await user.click(within(code).getByRole('radio', { name: 'Pull request' }));
      expect(await within(code).findByText(PR.ASK_OWNER)).toBeInTheDocument();
      expect(within(code).queryByRole('button', { name: 'Create pull request' })).not.toBeInTheDocument();
      expect(within(code).queryByRole('button', { name: 'Code is changed' })).not.toBeInTheDocument();
    });

    it('shows the open pull request and its checks', async () => {
      connected();
      plan(204);
      pullRequest({});
      renderApp('/projects/1/fix-plan', { as: DEVELOPER });
      const open = await next('Pull request #12 with 1 fix');
      expect(open).toHaveTextContent('Checks passed');
      expect(within(open).getByRole('link', { name: 'Open in GitHub' })).toHaveAttribute(
        'href',
        'https://github.com/example/petclinic/pull/12',
      );
    });

    it('says why it failed and lets the user try again', async () => {
      connected();
      plan(204);
      pullRequest({ status: 'FAILED', failure: 'RUN_FAILED', number: null });
      renderApp('/projects/1/fix-plan', { as: DEVELOPER });
      expect(await screen.findByText(PR.FAILURE.RUN_FAILED)).toBeInTheDocument();
      expect(screen.getByRole('button', { name: 'Create pull request' })).toBeEnabled();
    });

    it('offers the fixes again after the pull request was closed', async () => {
      connected();
      plan(204);
      pullRequest({ status: 'CLOSED' });
      renderApp('/projects/1/fix-plan', { as: DEVELOPER });
      expect(await screen.findByText(PR.CLOSED(12))).toBeInTheDocument();
      expect(screen.getByRole('button', { name: 'Create pull request' })).toBeEnabled();
    });
  });
});
