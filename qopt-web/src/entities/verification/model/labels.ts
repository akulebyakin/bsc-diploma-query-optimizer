import type { VerificationStatus } from '@/shared/api/types';
import type { ChipTone, IconName } from '@/shared/ui';

export const verificationStatuses: Record<
  VerificationStatus,
  { label: string; tone: ChipTone; icon: IconName }
> = {
  QUEUED: { label: 'Queued', tone: 'neutral', icon: 'circle' },
  RUNNING: { label: 'Running', tone: 'info', icon: 'loader-circle' },
  DONE: { label: 'Finished', tone: 'success', icon: 'circle-check' },
  FAILED: { label: 'Failed', tone: 'danger', icon: 'circle-x' },
  REFUSED: { label: 'Not started', tone: 'danger', icon: 'circle-minus' },
  CANCELLED: { label: 'Cancelled', tone: 'neutral', icon: 'x' },
};

/** The four steps of SCR-08, numbered because they are a real sequence (ADR 0103). */
export function verificationSteps(runs: number): string[] {
  return [
    'Start a fresh database copy',
    'Prepare it without and with the change',
    `Run the workload ${runs} times each way, in random order`,
    'Compare and compute the verdict',
  ];
}
