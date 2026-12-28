import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { renderApp } from '@/test/render';

describe('ReportPage (ADR 0045)', () => {
  afterEach(() => vi.restoreAllMocks());

  it('is opened from the Verifications page and lists problems, suggestions and verifications of the period', async () => {
    const user = userEvent.setup();
    renderApp('/projects/1/verifications', { as: 'developer@example.org' });
    await user.click(await screen.findByRole('link', { name: 'Project report' }));
    expect(await screen.findByRole('heading', { level: 1, name: 'Project report' })).toBeInTheDocument();
    const totals = await screen.findByLabelText('Totals');
    expect(within(totals).getByText('Problems')).toBeInTheDocument();
    expect(screen.getByRole('table', { name: 'Problems found in the period' })).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'Suggestions' })).toBeInTheDocument();
    expect(
      screen.getByRole('heading', { name: 'Verifications requested in the period' }),
    ).toBeInTheDocument();
    expect(screen.getByRole('radio', { name: 'Last 7 days' })).toBeChecked();
  });

  it('downloads the report as CSV and prints it', async () => {
    const user = userEvent.setup();
    const createUrl = vi.fn(() => 'blob:report');
    Object.assign(URL, { createObjectURL: createUrl, revokeObjectURL: vi.fn() });
    const click = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => undefined);
    const print = vi.spyOn(window, 'print').mockImplementation(() => undefined);
    renderApp('/projects/1/report', { as: 'developer@example.org' });
    const csv = await screen.findByRole('button', { name: 'Download CSV' });
    await waitFor(() => expect(csv).toBeEnabled());
    await user.click(csv);
    expect(createUrl).toHaveBeenCalledTimes(1);
    const blob = (createUrl.mock.calls[0] as unknown as [Blob])[0];
    const text = await new Promise<string>((resolve) => {
      const reader = new FileReader();
      reader.onload = () => resolve(reader.result as string);
      reader.readAsText(blob);
    });
    expect(text.split('\r\n')[0]).toBe('section,id,title,type,status,verdict,speedup,date,related');
    expect(click).toHaveBeenCalled();
    await user.click(screen.getByRole('button', { name: 'Print' }));
    expect(print).toHaveBeenCalled();
  });

  it('changes the period', async () => {
    const user = userEvent.setup();
    renderApp('/projects/1/report', { as: 'developer@example.org' });
    await user.click(await screen.findByRole('radio', { name: 'Last 30 days' }));
    expect(screen.getByRole('radio', { name: 'Last 30 days' })).toBeChecked();
    expect(await screen.findByRole('heading', { name: 'Problems found in the period' })).toBeInTheDocument();
  });
});
