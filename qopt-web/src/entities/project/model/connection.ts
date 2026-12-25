import type { ConnectionState } from '@/shared/api';

export type ConnectionTone = 'success' | 'neutral' | 'warning' | 'danger';

/** One word and one colour per connection state (ADR 0060); the reason sits behind the info button. */
export const CONNECTION: Record<ConnectionState, { label: string; tone: ConnectionTone; hint: string }> = {
  LIVE: { label: 'Live', tone: 'success', hint: 'Queries arrived in the last 2 minutes.' },
  IDLE: {
    label: 'Idle',
    tone: 'neutral',
    hint: 'The application is running but sent no queries for 2 minutes.',
  },
  SILENT: {
    label: 'Not connected',
    tone: 'warning',
    hint: 'Nothing arrived for more than 3 minutes: the application is stopped or cannot reach the platform.',
  },
  REJECTED: {
    label: 'Wrong key',
    tone: 'danger',
    hint: 'The application sends the old access key. Put the new key in its settings and restart it.',
  },
  WAITING: {
    label: 'Never connected',
    tone: 'neutral',
    hint: 'Nothing has arrived since the key was created.',
  },
};

/** States that need the user: the Problems page shows a one-line banner for them. */
export const needsAttention = (state: ConnectionState | undefined) =>
  state === 'SILENT' || state === 'REJECTED' || state === 'WAITING';
