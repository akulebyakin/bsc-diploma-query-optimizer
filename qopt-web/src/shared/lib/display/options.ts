import type { SegmentOption } from '@/shared/ui';
import type { Density, MotionChoice, ThemeChoice } from './display-store';

/** Choices of SCR-15; the theme options are also the account menu switch. */
export const themeOptions: readonly SegmentOption<ThemeChoice>[] = [
  { value: 'system', label: 'System', icon: 'monitor' },
  { value: 'light', label: 'Light', icon: 'sun' },
  { value: 'dark', label: 'Dark', icon: 'moon' },
];

export const densityOptions: readonly SegmentOption<Density>[] = [
  { value: 'comfortable', label: 'Comfortable' },
  { value: 'compact', label: 'Compact' },
];

export const motionOptions: readonly SegmentOption<MotionChoice>[] = [
  { value: 'system', label: 'System' },
  { value: 'reduce', label: 'Reduce motion' },
];
