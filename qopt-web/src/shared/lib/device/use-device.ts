import { useSyncExternalStore } from 'react';
import { describeDevice, type Device, type DeviceSignals } from './describe-device';

/** Media features that change without a resize (a mouse plugged in, dark mode at sunset, a fold opened). */
const QUERIES = {
  coarse: '(pointer: coarse)',
  fine: '(pointer: fine)',
  hover: '(hover: hover)',
  dark: '(prefers-color-scheme: dark)',
  reducedMotion: '(prefers-reduced-motion: reduce)',
  moreContrast: '(prefers-contrast: more)',
  lessContrast: '(prefers-contrast: less)',
  customContrast: '(prefers-contrast: custom)',
  twoSegments: '(horizontal-viewport-segments: 2)',
} as const;

const matches = (query: string) => window.matchMedia(query).matches;

function readSignals(): DeviceSignals {
  return {
    width: window.innerWidth,
    height: window.innerHeight,
    pixelRatio: window.devicePixelRatio || 1,
    pointer: matches(QUERIES.coarse) ? 'coarse' : matches(QUERIES.fine) ? 'fine' : 'none',
    hover: matches(QUERIES.hover),
    colorScheme: matches(QUERIES.dark) ? 'dark' : 'light',
    reducedMotion: matches(QUERIES.reducedMotion),
    contrast: matches(QUERIES.moreContrast)
      ? 'more'
      : matches(QUERIES.lessContrast)
        ? 'less'
        : matches(QUERIES.customContrast)
          ? 'custom'
          : 'no-preference',
    segments: matches(QUERIES.twoSegments) ? 2 : 1,
  };
}

let cachedKey = '';
let cached: Device | null = null;

/** The same object while the signals are the same, so useSyncExternalStore does not loop or rerender. */
function getSnapshot(): Device {
  const signals = readSignals();
  const key = JSON.stringify(signals);
  if (!cached || key !== cachedKey) {
    cachedKey = key;
    cached = describeDevice(signals);
  }
  return cached;
}

function subscribe(onChange: () => void): () => void {
  window.addEventListener('resize', onChange);
  window.addEventListener('orientationchange', onChange);
  const lists = Object.values(QUERIES).map((query) => window.matchMedia(query));
  lists.forEach((list) => list.addEventListener('change', onChange));
  return () => {
    window.removeEventListener('resize', onChange);
    window.removeEventListener('orientationchange', onChange);
    lists.forEach((list) => list.removeEventListener('change', onChange));
  };
}

/** Rendered on the server or in a test without a window: a desktop with a mouse. */
const fallback = describeDevice({
  width: 1440,
  height: 900,
  pixelRatio: 1,
  pointer: 'fine',
  hover: true,
  colorScheme: 'light',
  reducedMotion: false,
  contrast: 'no-preference',
  segments: 1,
});

/**
 * One hook for everything the layout needs to know about the device (ADR 0014): width class, orientation, aspect
 * ratio, pixel ratio, pointer, hover, colour scheme, reduced motion, contrast, foldable segments; and from them the
 * navigation (tab bar, rail, sidebar) and the number of panes. Updates on resize and on any media feature change.
 */
export function useDevice(): Device {
  return useSyncExternalStore(subscribe, getSnapshot, () => fallback);
}
