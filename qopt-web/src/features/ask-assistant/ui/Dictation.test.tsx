import { act, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { afterEach, describe, expect, it } from 'vitest';
import { server } from '@/mocks/server';
import type {
  AssistantConversation,
  AssistantInfo,
  AssistantMessage,
  SendMessageRequest,
} from '@/shared/api/types';
import { renderWithProviders, signInAs } from '@/test/render';
import type { Recognition } from '../model/useDictation';
import { AskAssistantButton } from './AskAssistantButton';

// Test data only: the recognized speech and the answer are written by this test.
const api = (path: string) => `*/api/v1${path}`;

const info: AssistantInfo = {
  model: 'test-model',
  fallbackModel: null,
  maxMessageLength: 2000,
  historyMessages: 20,
  historyTtlHours: 24,
  label: 'Generated, not tested',
  promptVersion: '000000000000',
};

const conversation: AssistantConversation = {
  id: '3f0c1a52-7c1e-4a8f-9f5e-2b8f0e4c9d12',
  projectId: 1,
  problemId: 101,
  problemType: null,
  createdAt: '2026-12-03T10:00:00Z',
  expiresAt: '2026-12-04T10:00:00Z',
  messages: [],
};

const message = (id: string, role: AssistantMessage['role'], text: string): AssistantMessage => ({
  id,
  role,
  text,
  createdAt: '2026-12-03T10:00:01Z',
  language: 'EN',
  containsSql: false,
  changesData: false,
});

let n = 0;
function assistantOn() {
  const sent: SendMessageRequest[] = [];
  server.use(
    http.get(api('/assistant'), () => HttpResponse.json(info)),
    http.post(api('/projects/:projectId/assistant/conversations'), () =>
      HttpResponse.json(conversation, { status: 201 }),
    ),
    http.post(api('/assistant/conversations/:id/messages'), async ({ request }) => {
      const body = (await request.json()) as SendMessageRequest;
      sent.push(body);
      n += 1;
      return HttpResponse.json({
        question: message(`q${n}`, 'USER', body.text ?? 'Explain this N+1 problem.'),
        answer: message(`a${n}`, 'ASSISTANT', `Test answer ${n}.`),
      });
    }),
  );
  return sent;
}

/** A stand-in for the browser's speech recognition that the test drives. */
class FakeRecognition implements Recognition {
  static last: FakeRecognition | null = null;
  lang = '';
  continuous = false;
  interimResults = false;
  onresult: Recognition['onresult'] = null;
  onerror: Recognition['onerror'] = null;
  onend: Recognition['onend'] = null;
  started = false;
  constructor() {
    FakeRecognition.last = this;
  }
  start() {
    this.started = true;
  }
  stop() {
    this.onend?.();
  }
  abort() {
    this.onend?.();
  }
  say(...results: [string, boolean][]) {
    const list = results.map(([transcript, isFinal]) => Object.assign([{ transcript }], { isFinal }));
    this.onresult?.({ resultIndex: 0, results: list });
  }
}

const w = window as unknown as { webkitSpeechRecognition?: unknown };

afterEach(() => {
  delete w.webkitSpeechRecognition;
  FakeRecognition.last = null;
  n = 0;
});

async function openPanel() {
  signInAs('developer@example.org');
  const user = userEvent.setup();
  renderWithProviders(<AskAssistantButton projectId={1} problemId={101} problemType="N_PLUS_ONE" />);
  await user.click(await screen.findByRole('button', { name: 'Explain with AI assistant' }));
  const dialog = screen.getByRole('dialog', { name: 'AI assistant' });
  await within(dialog).findByText('Test answer 1.');
  return { user, dialog };
}

describe('Dictation in the assistant (ADR 0053)', () => {
  it('has no dictation button where the browser cannot recognize speech', async () => {
    assistantOn();
    const { dialog } = await openPanel();
    expect(within(dialog).getByRole('button', { name: 'Send' })).toBeInTheDocument();
    expect(within(dialog).queryByRole('button', { name: /Dictat/ })).toBeNull();
  });

  it('writes the dictated words into the question field, after the typed ones, and sends them', async () => {
    w.webkitSpeechRecognition = FakeRecognition;
    const sent = assistantOn();
    const { user, dialog } = await openPanel();
    const field = within(dialog).getByRole('textbox', { name: 'Your question' });
    await user.type(field, 'Then');

    await user.click(within(dialog).getByRole('button', { name: 'Dictate' }));
    const r = FakeRecognition.last!;
    expect(r.started).toBe(true);
    expect(r.continuous).toBe(true);
    expect(within(dialog).getByRole('button', { name: 'Stop dictation' })).toHaveAttribute(
      'aria-pressed',
      'true',
    );

    act(() => r.say(['why is', false]));
    expect(field).toHaveValue('Then why is');
    act(() => r.say(['why is the index', true], ['not used', false]));
    expect(field).toHaveValue('Then why is the index not used');

    await user.click(within(dialog).getByRole('button', { name: 'Send' }));
    await waitFor(() => expect(sent.at(-1)).toEqual({ text: 'Then why is the index not used' }));
    expect(within(dialog).getByRole('button', { name: 'Dictate' })).toHaveAttribute('aria-pressed', 'false');
    await waitFor(() => expect(field).toHaveValue(''));
  });

  it('keeps only the recognized words on stop and explains a blocked microphone', async () => {
    w.webkitSpeechRecognition = FakeRecognition;
    assistantOn();
    const { user, dialog } = await openPanel();
    const field = within(dialog).getByRole('textbox', { name: 'Your question' });

    await user.click(within(dialog).getByRole('button', { name: 'Dictate' }));
    act(() => FakeRecognition.last!.say(['add an index', true], ['on', false]));
    await user.click(within(dialog).getByRole('button', { name: 'Stop dictation' }));
    expect(field).toHaveValue('add an index');

    await user.click(within(dialog).getByRole('button', { name: 'Dictate' }));
    act(() => {
      FakeRecognition.last!.onerror?.({ error: 'not-allowed' });
      FakeRecognition.last!.onend?.();
    });
    expect(within(dialog).getByText(/needs access to the microphone/)).toBeInTheDocument();
  });
});
