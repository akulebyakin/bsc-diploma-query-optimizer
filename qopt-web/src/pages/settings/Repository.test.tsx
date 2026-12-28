import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { describe, expect, it, vi } from 'vitest';
import { db } from '@/mocks/db';
import { server } from '@/mocks/server';
import { PR, V } from '@/shared/config/messages';
import { renderApp } from '@/test/render';

const PATH = '/projects/1/settings/repository';
const ADMIN = 'admin@example.org';

const CONNECTED = {
  repository: 'example/petclinic',
  baseBranch: 'main',
  workflowFound: true,
  canBeConnected: true,
  appRegistered: true,
};

/** A platform without a GitHub App: connected with a token. */
function noApp() {
  db.repositories[1] = {
    repository: null,
    baseBranch: null,
    workflowFound: false,
    canBeConnected: true,
    appRegistered: false,
  };
}

async function signedIn() {
  renderApp(PATH, { as: ADMIN });
  const user = userEvent.setup();
  await user.click(await screen.findByRole('button', { name: 'Connect GitHub' }));
  return { user };
}

async function fill(repository: string, token: string) {
  const user = userEvent.setup();
  await user.click(await screen.findByRole('button', { name: 'Use a token' }));
  await user.type(screen.getByLabelText('Repository'), repository);
  if (token) await user.type(screen.getByLabelText('Token'), token);
  await user.click(screen.getByRole('button', { name: 'Connect' }));
  return user;
}

describe('Repository (SCR-20, ADR 0092, ADR 0102)', () => {
  it('connects a repository and disconnects it again', async () => {
    noApp();
    renderApp(PATH, { as: ADMIN });
    const user = await fill('https://github.com/example/petclinic.git', 'github_pat_1');
    expect(await screen.findByRole('link', { name: 'example/petclinic' })).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Disconnect' }));
    await user.click(screen.getAllByRole('button', { name: 'Disconnect' }).at(-1)!);
    expect(await screen.findByRole('button', { name: 'Connect GitHub' })).toBeInTheDocument();
  });

  it('checks both fields before it asks GitHub', async () => {
    noApp();
    renderApp(PATH, { as: ADMIN });
    await fill('petclinic', '');
    expect(screen.getByText(V.V18)).toBeInTheDocument();
    expect(screen.getByText(V.V20)).toBeInTheDocument();
    expect(db.repositories[1]?.repository).toBeNull();
  });

  it.each([
    [422, { code: 'VALIDATION_FAILED', fieldErrors: [{ field: 'token', code: 'OUT_OF_RANGE' }] }, V.V21],
    [422, { code: 'VALIDATION_FAILED', fieldErrors: [{ field: 'repository', code: 'OUT_OF_RANGE' }] }, V.V19],
    [503, { code: 'GITHUB_UNAVAILABLE' }, PR.FAILURE.GITHUB_UNAVAILABLE],
  ])('names what GitHub refused (%s)', async (status, body, text) => {
    server.use(
      http.put('*/api/v1/projects/1/repository', () => HttpResponse.json({ ...body, status }, { status })),
    );
    noApp();
    renderApp(PATH, { as: ADMIN });
    await fill('example/petclinic', 'github_pat_1');
    expect(await screen.findByText(text)).toBeInTheDocument();
  });

  it('connects a repository chosen from the list of the GitHub App', async () => {
    const { user } = await signedIn();
    const list = await screen.findByLabelText('Repository');
    await user.click(screen.getByRole('button', { name: 'Connect' }));
    expect(screen.getByText(V.V24)).toBeInTheDocument();
    await user.selectOptions(list, 'example/petclinic (private)');
    expect(screen.getByRole('link', { name: 'Add repositories' })).toHaveAttribute(
      'href',
      'https://github.com/apps/query-optimizer/installations/new',
    );
    await user.click(screen.getByRole('button', { name: 'Connect' }));
    expect(await screen.findByRole('link', { name: 'example/petclinic' })).toBeInTheDocument();
  });

  it('asks for the sign-in again when GitHub has forgotten the person', async () => {
    const { user } = await signedIn();
    await user.selectOptions(await screen.findByLabelText('Repository'), 'example/shop');
    db.gitHubSignedIn = false;
    await user.click(screen.getByRole('button', { name: 'Connect' }));
    expect(await screen.findByRole('button', { name: 'Connect GitHub' })).toBeInTheDocument();
  });

  it('sends the manifest of the GitHub App to GitHub', async () => {
    noApp();
    const submit = vi.spyOn(HTMLFormElement.prototype, 'submit').mockImplementation(function (
      this: HTMLFormElement,
    ) {
      expect(this.action).toBe('https://github.com/settings/apps/new?state=demo');
      expect(new FormData(this).get('manifest')).toBe('{}');
    });
    renderApp(PATH, { as: ADMIN });
    await userEvent.click(await screen.findByRole('button', { name: 'Connect GitHub' }));
    await waitFor(() => expect(submit).toHaveBeenCalledOnce());
    submit.mockRestore();
  });

  it('says that GitHub did not finish', async () => {
    renderApp(`${PATH}?github=failed`, { as: ADMIN });
    expect(await screen.findByText(PR.NOT_FINISHED)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'New GitHub App' })).toBeInTheDocument();
  });

  it('opens a pull request with the workflow for an own runner', async () => {
    db.repositories[1] = { ...CONNECTED, workflowFound: false };
    let labels: unknown;
    const listen = async ({ request }: { request: Request }) => {
      if (request.url.endsWith('/repository/workflow')) labels = JSON.parse(await request.clone().text());
    };
    server.events.on('request:start', (event) => void listen(event));
    renderApp(PATH, { as: ADMIN });
    const user = userEvent.setup();
    await user.click(await screen.findByLabelText('Own runner'));
    expect(screen.getByRole('link', { name: 'Add a runner' })).toHaveAttribute(
      'href',
      'https://github.com/example/petclinic/settings/actions/runners/new',
    );
    const field = screen.getByLabelText('Labels');
    await user.clear(field);
    await user.type(field, 'self-hosted, a b');
    await user.click(screen.getByRole('button', { name: 'Create pull request' }));
    expect(screen.getByText(V.V22)).toBeInTheDocument();
    await user.clear(field);
    await user.type(field, 'self-hosted, linux');
    await user.click(screen.getByRole('button', { name: 'Create pull request' }));
    expect(await screen.findByRole('link', { name: '2. Merge pull request' })).toHaveAttribute(
      'href',
      'https://github.com/example/petclinic/pull/11',
    );
    expect(labels).toEqual({ runnerLabels: ['self-hosted', 'linux'] });
    server.events.removeAllListeners();
  });

  it('changes the runner of an existing workflow, and names a refusal', async () => {
    db.repositories[1] = { ...CONNECTED };
    server.use(
      http.post('*/api/v1/projects/1/repository/workflow', () =>
        HttpResponse.json({ code: 'VALIDATION_FAILED', status: 422 }, { status: 422 }),
      ),
    );
    renderApp(PATH, { as: ADMIN });
    const user = userEvent.setup();
    await user.click(await screen.findByRole('button', { name: 'Change runner' }));
    await user.click(screen.getByRole('button', { name: 'Create pull request' }));
    expect(await screen.findByText(PR.WORKFLOW_REFUSED)).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Cancel' }));
    expect(screen.getByRole('button', { name: 'Change runner' })).toBeInTheDocument();
  });

  it('shows a member only the state', async () => {
    renderApp(PATH, { as: 'developer@example.org' });
    expect(await screen.findByText('Ask the owner of the project to connect GitHub')).toBeInTheDocument();
    await waitFor(() => expect(screen.queryByLabelText('Token')).not.toBeInTheDocument());
  });

  it('names the other ways when the server has no secret', async () => {
    noApp();
    Object.assign(db.repositories[1]!, { canBeConnected: false });
    renderApp(PATH, { as: ADMIN });
    expect(await screen.findByText('Pull requests are switched off on this server')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Open Fix plan' })).toHaveAttribute(
      'href',
      '/projects/1/fix-plan',
    );
  });
});
