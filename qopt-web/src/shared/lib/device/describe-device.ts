import { breakpoints } from '@/shared/config/breakpoints';

/** What the browser reports about the screen and the user's settings. */
export interface DeviceSignals {
  /** Layout viewport in CSS pixels. */
  width: number;
  height: number;
  pixelRatio: number;
  pointer: 'coarse' | 'fine' | 'none';
  hover: boolean;
  colorScheme: 'light' | 'dark';
  reducedMotion: boolean;
  contrast: 'more' | 'less' | 'custom' | 'no-preference';
  /** Horizontal viewport segments: 2 on a foldable whose window spans the fold. */
  segments: number;
}

export type WidthClass = 'watch' | 'mobile' | 'tablet' | 'desktop' | 'large';
export type Navigation = 'icon-row' | 'tab-bar' | 'rail' | 'sidebar';

export interface Device extends DeviceSignals {
  widthClass: WidthClass;
  orientation: 'portrait' | 'landscape';
  aspectRatio: number;
  ultrawide: boolean;
  foldable: boolean;
  touch: boolean;
  /** Main navigation of the shell for this device (ADR 0014). */
  navigation: Navigation;
  /** Content panes the page may show side by side: list, details, suggestions. */
  panes: 1 | 2 | 3;
}

function widthClassOf(width: number): WidthClass {
  if (width < breakpoints.mobileMin) return 'watch';
  if (width < breakpoints.tabletMin) return 'mobile';
  if (width < breakpoints.desktopMin) return 'tablet';
  if (width < breakpoints.largeMin) return 'desktop';
  return 'large';
}

const navigationOf: Record<WidthClass, Navigation> = {
  watch: 'icon-row',
  mobile: 'tab-bar',
  tablet: 'rail',
  desktop: 'sidebar',
  large: 'sidebar',
};

/**
 * Pure rules of ADR 0014: device class, navigation and number of panes from the signals. The same rules are the
 * custom media of styles/breakpoints.css; this copy lets components choose what to render, not only how it looks.
 */
export function describeDevice(signals: DeviceSignals): Device {
  const { width, height } = signals;
  const widthClass = widthClassOf(width);
  const aspectRatio = height > 0 ? width / height : 1;
  const ultrawide = width >= breakpoints.largeMin && aspectRatio >= breakpoints.ultrawideMinAspect;
  const foldable =
    signals.segments >= 2 ||
    (widthClass === 'tablet' &&
      aspectRatio >= breakpoints.foldableMinAspect &&
      aspectRatio <= breakpoints.foldableMaxAspect);
  let panes: Device['panes'] = 1;
  if (widthClass === 'desktop' || widthClass === 'large') panes = ultrawide ? 3 : 2;
  else if (foldable) panes = 2;
  return {
    ...signals,
    widthClass,
    orientation: width > height ? 'landscape' : 'portrait',
    aspectRatio,
    ultrawide,
    foldable,
    touch: signals.pointer === 'coarse' || !signals.hover,
    navigation: navigationOf[widthClass],
    panes,
  };
}
