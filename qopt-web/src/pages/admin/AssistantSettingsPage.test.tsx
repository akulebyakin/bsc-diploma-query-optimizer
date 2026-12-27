import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import { server } from '@/mocks/server';
import type { AssistantModelRequest, AssistantSettings } from '@/shared/api';
import { renderApp } from '@/test/render';

const settingsUrl = '*/api/v1/assistant/settings';

const providers: AssistantSettings['providers'] = [
  { code: 'OPENAI', name: 'OpenAI', baseUrl: 'https://api.openai.com/v1' },
  {
    code: 'GEMINI',
    name: 'Google Gemini',
    baseUrl: 'https://generativelanguage.googleapis.com/v1beta/openai',
  },
  { code: 'ANTHROPIC', name: 'Anthropic Claude', baseUrl: 'https://api.anthropic.com/v1' },
  { code: 'CUSTOM', name: 'Other OpenAI-compatible server', baseUrl: null },
];

function stored(): AssistantSettings {
  return {
    enabled: true,
    keysCanBeStored: true,
    providers,
    models: [
      {
        slot: 'PRIMARY',
        source: 'APPLICATION',
        provider: 'GEMINI',
        baseUrl: 'https://generativelanguage.googleapis.com/v1beta/openai',
        model: 'gemini-3.5-flash-lite',
        keySet: true,
        keyHint: 'x9Qa',
        keyUnreadable: false,
        reasoningEffort: null,
        inputUsdPerMillion: 0.1,
        outputUsdPerMillion: 0.4,
        updatedAt: '2026-12-17T10:00:00Z',
      },
      {
        slot: 'FALLBACK',
        source: 'ENVIRONMENT',
        provider: 'OPENAI',
        baseUrl: 'https://api.openai.com/v1',
        model: 'gpt-4.1-mini',
        keySet: true,
        keyHint: null,
        keyUnreadable: false,
        reasoningEffort: null,
        inputUsdPerMillion: 0.4,
        outputUsdPerMillion: 1.6,
        updatedAt: null,
      },
    ],
  };
}

async function open(settings = stored()) {
  server.use(http.get(settingsUrl, () => HttpResponse.json(settings)));
  const user = userEvent.setup();
  renderApp('/admin/assistant', { as: 'admin@example.org' });
  const main = await screen.findByRole('region', { name: 'Main model' });
  return { user, main, fallback: screen.getByRole('region', { name: 'Fallback model' }) };
}

describe('AssistantSettingsPage (ADR 0054)', () => {
  it('shows where each model comes from and never the key, only its last characters', async () => {
    const { main, fallback } = await open();
    expect(within(main).getByText('Set here')).toBeInTheDocument();
    expect(within(main).getByText(/ending in …x9Qa/)).toBeInTheDocument();
    expect(within(main).getByLabelText('API key')).toHaveValue('');
    expect(within(main).getByLabelText('Model')).toHaveValue('gemini-3.5-flash-lite');
    expect(within(fallback).getByText('From the deployment')).toBeInTheDocument();
    expect(within(fallback).queryByRole('button', { name: 'Remove' })).not.toBeInTheDocument();
  });

  it('saves a new model with its key and keeps the key out of the form afterwards', async () => {
    let sent: AssistantModelRequest | undefined;
    server.use(
      http.put(`${settingsUrl}/fallback`, async ({ request }) => {
        sent = (await request.json()) as AssistantModelRequest;
        const next = stored();
        next.models[1] = {
          ...next.models[1]!,
          source: 'APPLICATION',
          provider: 'OPENAI',
          model: sent.model,
          keyHint: 'cd12',
          updatedAt: '2026-12-17T11:00:00Z',
        };
        return HttpResponse.json(next);
      }),
    );
    const { user, fallback } = await open();
    const model = within(fallback).getByLabelText('Model');
    await user.clear(model);
    await user.type(model, 'gpt-5-mini');
    await user.type(within(fallback).getByLabelText('API key'), 'sk-test-abcd12');
    await user.click(within(fallback).getByRole('button', { name: 'Save' }));
    expect(await screen.findByText(/Fallback model saved/)).toBeInTheDocument();
    expect(sent).toEqual({
      provider: 'OPENAI',
      model: 'gpt-5-mini',
      apiKey: 'sk-test-abcd12',
      inputUsdPerMillion: 0.4,
      outputUsdPerMillion: 1.6,
    });
    expect(within(fallback).getByLabelText('API key')).toHaveValue('');
    expect(await within(fallback).findByText(/ending in …cd12/)).toBeInTheDocument();
  });

  it('asks for the key when the server says a new provider has none', async () => {
    server.use(
      http.put(`${settingsUrl}/primary`, () =>
        HttpResponse.json(
          {
            type: 'about:blank',
            status: 422,
            code: 'VALIDATION_FAILED',
            fieldErrors: [{ field: 'apiKey', code: 'REQUIRED' }],
          },
          { status: 422, headers: { 'Content-Type': 'application/problem+json' } },
        ),
      ),
    );
    const { user, main } = await open();
    await user.selectOptions(within(main).getByLabelText('Provider'), 'OPENAI');
    await user.click(within(main).getByRole('button', { name: 'Save' }));
    expect(await within(main).findByText('Enter the key of this provider.')).toBeInTheDocument();
  });

  it('requires a server address for another OpenAI-compatible server', async () => {
    const { user, main } = await open();
    await user.selectOptions(within(main).getByLabelText('Provider'), 'CUSTOM');
    await user.click(within(main).getByRole('button', { name: 'Test connection' }));
    expect(within(main).getByText('Enter the address of the server.')).toBeInTheDocument();
  });

  it('fills in the settings of Claude, and the saved ones again when the provider is changed back', async () => {
    const { user, main } = await open();
    const provider = within(main).getByLabelText('Provider');
    await user.selectOptions(provider, 'ANTHROPIC');
    expect(within(main).getByLabelText('Model')).toHaveValue('claude-haiku-5-5');
    expect(within(main).getByLabelText('Reasoning effort (optional)')).toHaveValue('low');
    expect(within(main).getByLabelText('Input price, $ per 1M tokens')).toHaveValue('0.1');
    expect(within(main).getByLabelText('Output price, $ per 1M tokens')).toHaveValue('0.5');
    await user.selectOptions(provider, 'OPENAI');
    expect(within(main).getByLabelText('Model')).toHaveValue('');
    await user.selectOptions(provider, 'GEMINI');
    expect(within(main).getByLabelText('Model')).toHaveValue('gemini-3.5-flash-lite');
  });

  it('reports the result of a test call', async () => {
    server.use(
      http.post(`${settingsUrl}/primary/test`, () =>
        HttpResponse.json({ ok: false, model: null, latencyMs: 210, error: 'CLIENT', detail: 'HTTP 401' }),
      ),
    );
    const { user, main } = await open();
    await user.click(within(main).getByRole('button', { name: 'Test connection' }));
    expect(await within(main).findByText(/Check the key and the model name/)).toBeInTheDocument();
    expect(within(main).getByText(/HTTP 401/)).toBeInTheDocument();
  });

  it('warns that nothing can be saved without an encryption secret (static demo)', async () => {
    const user = userEvent.setup();
    renderApp('/admin/assistant', { as: 'admin@example.org' });
    expect(await screen.findByText('Keys cannot be stored')).toBeInTheDocument();
    expect(screen.getByText('The assistant is off')).toBeInTheDocument();
    const main = screen.getByRole('region', { name: 'Main model' });
    expect(within(main).getByRole('button', { name: 'Save' })).toBeDisabled();
    await user.type(within(main).getByLabelText('Model'), 'gpt-4.1-mini');
    expect(within(main).getByRole('button', { name: 'Test connection' })).toBeEnabled();
  });
});
