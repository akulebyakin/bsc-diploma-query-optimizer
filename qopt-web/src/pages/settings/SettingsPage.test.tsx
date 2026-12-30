import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import { db } from '@/mocks/db';
import { server } from '@/mocks/server';
import { ERR } from '@/shared/config/messages';
import { renderApp } from '@/test/render';

const row = (name: string) => screen.getByRole('heading', { level: 2, name }).closest('li')!;

describe('SettingsPage (ADR 0109)', () => {
  it('shows every setting with its state and one bright button for the first missing one', async () => {
    renderApp('/projects/3/settings', { as: 'developer@example.org' });
    const first = await screen.findByRole('link', { name: 'Connect the application' });
    expect(first).toHaveAttribute('href', '/projects/3/settings/connection');
    expect(within(row('Application')).getAllByRole('link')).toHaveLength(1);
    expect(within(row('Members')).getByText(/^\d+ (person|people)$/)).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Add a database copy' })).not.toBeInTheDocument();
  });

  it('opens a row in place and closes it again', async () => {
    const user = userEvent.setup();
    renderApp('/projects/1/settings', { as: 'developer@example.org' });
    await user.click(await screen.findByRole('link', { name: /^Members \d+ people$/ }));
    expect(window.location.pathname).toBe('/projects/1/settings/members');
    expect(await within(row('Members')).findByRole('table', { name: 'Members' })).toBeInTheDocument();
    await user.click(screen.getByRole('link', { name: /^Members/, expanded: true }));
    expect(window.location.pathname).toBe('/projects/1/settings');
    expect(screen.queryByRole('table')).not.toBeInTheDocument();
  });

  it('counts one member as a person', async () => {
    db.projects[0]!.members = [];
    renderApp('/projects/1/settings', { as: 'admin@example.org' });
    expect(await screen.findByText('1 person')).toBeInTheDocument();
  });

  it('keeps the other rows when one setting cannot be loaded', async () => {
    server.use(
      http.get('*/api/v1/projects/:projectId/repository', () =>
        HttpResponse.json({ status: 500, code: 'INTERNAL' }, { status: 500 }),
      ),
    );
    renderApp('/projects/1/settings/repository', { as: 'developer@example.org' });
    await screen.findByRole('heading', { level: 2, name: 'GitHub' });
    expect(await within(row('GitHub')).findByText(ERR.ERR11('repository'))).toBeInTheDocument();
    expect(await within(row('Application')).findByText('Live')).toBeInTheDocument();
  });
});
