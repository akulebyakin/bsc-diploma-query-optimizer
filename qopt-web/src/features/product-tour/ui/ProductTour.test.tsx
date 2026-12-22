import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it } from 'vitest';
import { renderApp } from '@/test/render';
import { TOUR_STORAGE_KEY } from '../model/store';

const tour = () => screen.findByRole('dialog', { name: 'Welcome to Query Optimizer' });

describe('ProductTour (ADR 0057)', () => {
  beforeEach(() => localStorage.removeItem(TOUR_STORAGE_KEY));

  it('opens by itself on the first visit and walks through every section to the connection steps', async () => {
    const user = userEvent.setup();
    renderApp('/projects/1/problems', { as: 'developer@example.org' });
    const dialog = await tour();
    expect(within(dialog).getByText('Step 1 of 7')).toBeInTheDocument();
    await user.click(within(dialog).getByRole('button', { name: 'Start the tour' }));
    for (const title of ['Your project', 'Problems', 'Suggestions', 'Verifications']) {
      expect(within(dialog).getByRole('heading', { name: title })).toHaveFocus();
      await user.click(within(dialog).getByRole('button', { name: 'Next' }));
    }
    expect(within(dialog).getByRole('heading', { name: 'Connect your project' })).toBeInTheDocument();
    expect(within(dialog).getAllByRole('listitem')).toHaveLength(3);
    await user.click(within(dialog).getByRole('link', { name: 'Open connection steps' }));
    await waitFor(() => expect(window.location.pathname).toBe('/projects/1/settings/connection'));
    // The tour goes on over the connection page with the remaining step.
    expect(await within(dialog).findByRole('heading', { name: 'Your account' })).toBeInTheDocument();
    await user.click(within(dialog).getByRole('button', { name: 'Finish' }));
    expect(JSON.parse(localStorage.getItem(TOUR_STORAGE_KEY)!)).toEqual([1]);
    // The longest walk through the whole app: 1.4 s on a free CI runner, over the default 5 s on a busy one.
  }, 15_000);

  it('does not open again after it was skipped', async () => {
    const user = userEvent.setup();
    const first = renderApp('/projects/1/problems', { as: 'developer@example.org' });
    await user.click(within(await tour()).getByRole('button', { name: 'Skip tour' }));
    expect(JSON.parse(localStorage.getItem(TOUR_STORAGE_KEY)!)).toEqual([1]);
    first.unmount();
    renderApp('/projects/1/problems', { as: 'developer@example.org' });
    await screen.findByRole('heading', { level: 1, name: 'Problems' });
    await new Promise((resolve) => setTimeout(resolve, 500));
    expect(screen.queryByText('Welcome to Query Optimizer')).not.toBeInTheDocument();
  });

  it('closes with Esc and opens again from the account menu', async () => {
    const user = userEvent.setup();
    renderApp('/projects/1/problems', { as: 'admin@example.org' });
    const dialog = await tour();
    expect(within(dialog).getByText('Step 1 of 8')).toBeInTheDocument();
    await user.keyboard('{Escape}');
    await waitFor(() => expect(screen.queryByText('Welcome to Query Optimizer')).not.toBeInTheDocument());
    await user.click(screen.getByRole('button', { name: /Account menu/ }));
    await user.click(screen.getByRole('button', { name: 'Take the tour' }));
    expect(await tour()).toBeInTheDocument();
  });
});
