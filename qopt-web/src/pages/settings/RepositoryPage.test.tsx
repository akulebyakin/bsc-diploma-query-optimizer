import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import { db } from '@/mocks/db';
import { server } from '@/mocks/server';
import { PR, V } from '@/shared/config/messages';
import { renderApp } from '@/test/render';

const PATH = '/projects/1/settings/repository';
const ADMIN = 'admin@example.org';

async function fill(repository: string, token: string) {
  const user = userEvent.setup();
  await user.type(await screen.findByLabelText('Repository'), repository);
  if (token) await user.type(screen.getByLabelText('Token'), token);
  await user.click(screen.getByRole('button', { name: 'Connect' }));
  return user;
}

describe('RepositoryPage (SCR-20, ADR 0092)', () => {
  it('connects a repository and disconnects it again', async () => {
    renderApp(PATH, { as: ADMIN });
    const user = await fill('https://github.com/example/petclinic.git', 'github_pat_1');
    expect(await screen.findByRole('link', { name: 'example/petclinic' })).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Disconnect' }));
    await user.click(screen.getAllByRole('button', { name: 'Disconnect' }).at(-1)!);
    expect(await screen.findByLabelText('Repository')).toBeInTheDocument();
  });

  it('checks both fields before it asks GitHub', async () => {
    renderApp(PATH, { as: ADMIN });
    await fill('petclinic', '');
    expect(screen.getByText(V.V18)).toBeInTheDocument();
    expect(screen.getByText(V.V20)).toBeInTheDocument();
    expect(db.repositories[1]).toBeUndefined();
  });

  it.each([
    [422, { code: 'VALIDATION_FAILED', fieldErrors: [{ field: 'token', code: 'OUT_OF_RANGE' }] }, V.V21],
    [422, { code: 'VALIDATION_FAILED', fieldErrors: [{ field: 'repository', code: 'OUT_OF_RANGE' }] }, V.V19],
    [503, { code: 'GITHUB_UNAVAILABLE' }, PR.FAILURE.GITHUB_UNAVAILABLE],
  ])('names what GitHub refused (%s)', async (status, body, text) => {
    server.use(
      http.put('*/api/v1/projects/1/repository', () => HttpResponse.json({ ...body, status }, { status })),
    );
    renderApp(PATH, { as: ADMIN });
    await fill('example/petclinic', 'github_pat_1');
    expect(await screen.findByText(text)).toBeInTheDocument();
  });

  it('gives the workflow file while the repository has none', async () => {
    db.repositories[1] = {
      repository: 'example/petclinic',
      baseBranch: 'main',
      workflowFound: false,
      canBeConnected: true,
    };
    renderApp(PATH, { as: ADMIN });
    expect(await screen.findByRole('link', { name: 'Add file' })).toHaveAttribute(
      'href',
      'https://github.com/example/petclinic/new/main?filename=.github/workflows/qopt-fix.yml',
    );
    expect(screen.getByLabelText('.github/workflows/qopt-fix.yml')).toHaveTextContent('claude-code-action');

    const file = screen.getByLabelText('.github/workflows/qopt-fix.yml');
    const runner = screen.getByLabelText('Runner');
    expect(file).toHaveTextContent('runs-on: ubuntu-latest');
    await userEvent.clear(runner);
    expect(file).toHaveTextContent('runs-on: ubuntu-latest');
    await userEvent.type(runner, 'self-hosted, linux,ci');
    expect(file).toHaveTextContent('runs-on: [self-hosted, linux, ci]');
    await userEvent.type(runner, ': x');
    expect(screen.getByText(V.V22)).toBeInTheDocument();
    expect(file).toHaveTextContent('runs-on: ubuntu-latest');
  });

  it('shows a member only the state', async () => {
    renderApp(PATH, { as: 'developer@example.org' });
    expect(await screen.findByText(PR.ASK_OWNER)).toBeInTheDocument();
    await waitFor(() => expect(screen.queryByLabelText('Token')).not.toBeInTheDocument());
  });

  it('says what the platform is missing', async () => {
    db.repositories[1] = { repository: null, baseBranch: null, workflowFound: false, canBeConnected: false };
    renderApp(PATH, { as: ADMIN });
    expect(await screen.findByText(PR.NO_SECRET)).toBeInTheDocument();
  });
});
