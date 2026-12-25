import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { CONNECTION } from '@/entities/project';
import { db } from '@/mocks/db';
import { C, I, S } from '@/shared/config/messages';
import { renderApp } from '@/test/render';

describe('ConnectionPage (SCR-04, SC1.5-SC1.7)', () => {
  it('shows the three setup steps with the masked key and the live state', async () => {
    renderApp('/projects/1/settings/connection', { as: 'developer@example.org' });
    expect(await screen.findByRole('heading', { level: 1, name: 'Project settings' })).toBeInTheDocument();
    const status = screen.getByRole('region', { name: 'Status' });
    expect(await within(status).findByText('Live')).toBeInTheDocument();
    expect(status).toHaveTextContent('Last datajust now');
    // S-03 confirms only a first contact seen on this page
    expect(screen.queryByText(S.S03('1,840', 6))).not.toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Open problems' })).toHaveAttribute(
      'href',
      '/projects/1/problems',
    );
    expect(screen.getByLabelText('application.properties')).toHaveTextContent('qopt.token=qopt_••••3f9a');
    expect(screen.getByRole('region', { name: 'Access key' })).toHaveTextContent('Key ending in 3f9a');
  });

  it('switches the Maven dependency between Spring Boot 3 and 4', async () => {
    const user = userEvent.setup();
    renderApp('/projects/1/settings/connection', { as: 'developer@example.org' });
    const maven = await screen.findByLabelText('Maven');
    expect(maven).toHaveTextContent('qopt-spring-boot3-starter');
    await user.click(screen.getByRole('radio', { name: 'Spring Boot 4' }));
    expect(maven).toHaveTextContent('qopt-spring-boot4-starter');
  });

  it('says "Not connected" with the time of the last contact when the application went quiet', async () => {
    renderApp('/projects/2/settings/connection', { as: 'developer@example.org' });
    const status = await screen.findByRole('region', { name: 'Status' });
    expect(await within(status).findByText('Not connected')).toBeInTheDocument();
    expect(status).toHaveTextContent('Last contact3 h ago');
    await userEvent.setup().click(within(status).getByRole('button', { name: 'About this state' }));
    expect(within(status).getByText(CONNECTION.SILENT.hint)).toBeInTheDocument();
  });

  it('says "Wrong key" and counts requests with the replaced key', async () => {
    Object.assign(
      db.projects.find((p) => p.id === 2)!,
      {
        lastRejectedAt: new Date().toISOString(),
        rejectedRequests: 12,
        replacedKeyHint: 'b71c',
      },
    );
    renderApp('/projects/2/settings/connection', { as: 'developer@example.org' });
    const status = await screen.findByRole('region', { name: 'Status' });
    expect(await within(status).findByText('Wrong key')).toBeInTheDocument();
    expect(within(status).getByRole('alert')).toHaveTextContent('Requests with the old key b71c: 12.');
  });

  it('shows the waiting state and the checklist (I-04) after a minute without queries', async () => {
    renderApp('/projects/3/settings/connection', { as: 'developer@example.org' });
    expect(await screen.findByText(/Waiting for the first queries from Billing API/)).toBeInTheDocument();
    // Billing API was registered 30 minutes ago in the demo data, so the checklist is due.
    expect(screen.getByText(I.I04)).toBeInTheDocument();
  });

  it('does not show the checklist during the first minute', async () => {
    const billing = db.projects.find((p) => p.id === 3)!;
    billing.tokenCreatedAt = new Date().toISOString();
    renderApp('/projects/3/settings/connection', { as: 'developer@example.org' });
    expect(await screen.findByText(/Waiting for the first queries/)).toBeInTheDocument();
    expect(screen.getByText('0:00')).toBeInTheDocument();
    expect(screen.queryByText(I.I04)).not.toBeInTheDocument();
  });

  it('hides "Create new key" from members who do not own the project', async () => {
    renderApp('/projects/1/settings/connection', { as: 'tech.lead@example.org' });
    await screen.findByRole('link', { name: 'Open problems' });
    expect(screen.queryByRole('button', { name: 'Create new key' })).not.toBeInTheDocument();
  });

  it('creates a new key after C-02 and shows it once', async () => {
    const user = userEvent.setup();
    renderApp('/projects/1/settings/connection', { as: 'admin@example.org' });
    await user.click(await screen.findByRole('button', { name: 'Create new key' }));
    const confirm = screen.getByRole('dialog', { name: 'Create a new access key?' });
    expect(confirm).toHaveTextContent(C.C02.text);
    await user.click(within(confirm).getByRole('button', { name: 'Create new key' }));
    const shown = await screen.findByRole('dialog', { name: 'New access key' });
    const key = within(shown).getByLabelText<HTMLInputElement>('Access key').value;
    expect(key).toMatch(/^qopt_/);
    await user.click(within(shown).getByRole('button', { name: 'Done' }));
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    await waitFor(() =>
      expect(screen.getByRole('region', { name: 'Access key' })).toHaveTextContent(
        `Key ending in ${key.slice(-4)}`,
      ),
    );
  });

  it('keeps the old key when C-02 is cancelled', async () => {
    const user = userEvent.setup();
    renderApp('/projects/1/settings/connection', { as: 'admin@example.org' });
    await user.click(await screen.findByRole('button', { name: 'Create new key' }));
    await user.click(screen.getByRole('button', { name: 'Cancel' }));
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(db.projects.find((p) => p.id === 1)?.tokenHint).toBe('3f9a');
  });

  it('copies a code block and confirms with S-02', async () => {
    const user = userEvent.setup();
    renderApp('/projects/1/settings/connection', { as: 'developer@example.org' });
    await user.click(await screen.findByRole('button', { name: 'Copy maven' }));
    expect(await screen.findByText(S.S02)).toBeInTheDocument();
    expect(await navigator.clipboard.readText()).toContain('qopt-spring-boot3-starter');
  });
});
