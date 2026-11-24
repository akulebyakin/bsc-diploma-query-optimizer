import type { ProblemStatus, ProblemType } from '@/shared/api/types';
import type { ChipTone, IconName } from '@/shared/ui';

export const problemTypes: Record<
  ProblemType,
  { label: string; long: string; tone: ChipTone; icon: IconName }
> = {
  N_PLUS_ONE: { label: 'N+1', long: 'Repeated queries (N+1)', tone: 'nplusone', icon: 'repeat' },
  FULL_SCAN: { label: 'Full table scan', long: 'Full table scan', tone: 'fullscan', icon: 'table' },
};

export const problemStatuses: Record<ProblemStatus, { label: string; tone: ChipTone; icon: IconName }> = {
  OPEN: { label: 'Open', tone: 'neutral', icon: 'circle' },
  NOT_DETECTED: { label: 'Not found in the latest analysis', tone: 'neutral', icon: 'circle-minus' },
};
