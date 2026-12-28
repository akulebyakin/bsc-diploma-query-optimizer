import type { ChipTone } from './Chip';

/** The strong colour of a chip tone, for bars and marks next to the chip (text colours: they pass 3:1 on surfaces). */
export function toneColor(tone: ChipTone): string {
  switch (tone) {
    case 'nplusone':
      return 'var(--color-type-nplusone-text)';
    case 'fullscan':
      return 'var(--color-type-fullscan-text)';
    case 'connection':
      return 'var(--color-type-connection-text)';
    case 'success':
      return 'var(--color-success-strong)';
    case 'danger':
      return 'var(--color-danger-strong)';
    case 'warning':
      return 'var(--color-warning-strong)';
    case 'info':
      return 'var(--color-info-text)';
    default:
      return 'var(--color-neutral-text)';
  }
}
