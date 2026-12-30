import type { EndpointTimes, QueryOrigin } from '@/shared/api';

export const originValues = ['HTTP', 'KAFKA', 'RABBIT', 'JMS', 'TEMPORAL', 'JOB', 'ASYNC', 'OTHER'] as const;

export const ORIGINS: Record<QueryOrigin, { label: string; color: string }> = {
  HTTP: { label: 'HTTP', color: 'var(--color-origin-http)' },
  KAFKA: { label: 'Kafka', color: 'var(--color-origin-kafka)' },
  RABBIT: { label: 'RabbitMQ', color: 'var(--color-origin-other)' },
  JMS: { label: 'JMS', color: 'var(--color-origin-other)' },
  TEMPORAL: { label: 'Temporal', color: 'var(--color-origin-temporal)' },
  JOB: { label: 'Jobs', color: 'var(--color-origin-job)' },
  ASYNC: { label: 'Async', color: 'var(--color-origin-async)' },
  OTHER: { label: 'Other', color: 'var(--color-origin-other)' },
};

/** What an endpoint is run by: its kind, and for a listener the first word of its name (ADR 0112). */
export function originOf(e: Pick<EndpointTimes, 'kind' | 'name'>): QueryOrigin {
  if (e.kind === 'ACTIVITY') return 'TEMPORAL';
  if (e.kind === 'LISTENER') return originValues.find((o) => e.name.startsWith(`${o} `)) ?? 'OTHER';
  return e.kind;
}

const FAILED: Partial<Record<QueryOrigin, string>> = {
  HTTP: 'Failed requests',
  KAFKA: 'Failed messages',
  RABBIT: 'Failed messages',
  JMS: 'Failed messages',
  TEMPORAL: 'Failed activities',
  JOB: 'Failed jobs',
};

/** Name of the figure: requests, messages and jobs fail apart from their queries. */
export const failedRunsOf = (origin: QueryOrigin) => FAILED[origin] ?? 'Failed runs';
