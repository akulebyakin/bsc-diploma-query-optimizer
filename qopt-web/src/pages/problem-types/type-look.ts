import { problemTypes } from '@/entities/problem';
import type { ProblemType } from '@/shared/api';
import type { ChipTone, IconName } from '@/shared/ui';

/** Colour and icon of a type. A server newer than this page may name a type the page does not know yet. */
export function typeLook(type: ProblemType): { tone: ChipTone; icon: IconName } {
  const known: Partial<typeof problemTypes> = problemTypes;
  return known[type] ?? { tone: 'neutral', icon: 'circle-alert' };
}
