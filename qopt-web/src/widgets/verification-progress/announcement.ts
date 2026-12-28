import type { Verification } from '@/shared/api';

export const stepTitles = [
  'Starting a fresh database copy',
  'Preparing it without and with the change',
  'Running the workload',
  'Computing the verdict',
];

/**
 * What screen readers hear while a verification waits or runs (SCR-08, 4.1.3). The page announces it through the
 * app's status region, which exists before the first state arrives, so the first message is read too.
 */
export function progressAnnouncement(v: Verification): string {
  const step = v.step ?? 0;
  if (v.status === 'RUNNING' && step) return `Step ${step} of 4: ${stepTitles[step - 1] ?? ''}`;
  return v.status === 'QUEUED' ? 'Waiting for a free worker' : '';
}
