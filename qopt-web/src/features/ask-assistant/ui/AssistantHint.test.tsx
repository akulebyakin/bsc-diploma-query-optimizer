import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { describe, expect, it, vi } from 'vitest';
import { server } from '@/mocks/server';
import type { AssistantInfo } from '@/shared/api/types';
import { renderWithProviders, signInAs } from '@/test/render';
import { AssistantHint } from './AssistantHint';

const info: AssistantInfo = {
  model: 'test-model',
  fallbackModel: null,
  maxMessageLength: 2000,
  historyMessages: 20,
  historyTtlHours: 24,
  label: 'Generated, not tested',
  promptVersion: '000000000000',
};

describe('AssistantHint (ADR 0051)', () => {
  it('offers to explain the top problem and stays hidden once the user hides it', async () => {
    signInAs('developer@example.org');
    server.use(http.get('*/api/v1/assistant', () => HttpResponse.json(info)));
    const user = userEvent.setup();
    const explainTop = vi.fn();
    const first = renderWithProviders(<AssistantHint onExplainTop={explainTop} />);
    const hint = await screen.findByRole('region', { name: 'AI assistant is on for this project' });
    expect(hint).not.toHaveTextContent('Answers are generated and not tested');
    await user.click(screen.getByRole('button', { name: 'About the AI assistant' }));
    expect(screen.getByRole('note')).toHaveTextContent('Answers are generated and not tested');
    await user.click(screen.getByRole('button', { name: 'Explain the top problem' }));
    expect(explainTop).toHaveBeenCalledOnce();

    await user.click(screen.getByRole('button', { name: 'Hide this hint' }));
    expect(screen.queryByRole('region')).toBeNull();
    first.unmount();
    renderWithProviders(<AssistantHint onExplainTop={explainTop} />);
    await waitFor(() => expect(screen.queryByRole('region')).toBeNull());
  });

  it('is not shown while the server has the assistant off (404)', async () => {
    signInAs('developer@example.org');
    let asked = false;
    server.use(
      http.get('*/api/v1/assistant', () => {
        asked = true;
        return HttpResponse.json({ status: 404, code: 'NOT_FOUND' }, { status: 404 });
      }),
    );
    renderWithProviders(<AssistantHint onExplainTop={() => undefined} />);
    await waitFor(() => expect(asked).toBe(true));
    expect(screen.queryByText(/assistant/i)).toBeNull();
  });
});
