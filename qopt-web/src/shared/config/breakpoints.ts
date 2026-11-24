import data from './breakpoints.json';

/** Breakpoints of ADR 0014 in CSS pixels; the single source for scripts. CSS uses styles/breakpoints.css. */
export const breakpoints = {
  watchMax: data.watchMax,
  mobileMin: data.mobileMin,
  tabletMin: data.tabletMin,
  desktopMin: data.desktopMin,
  largeMin: data.largeMin,
  contentMax: data.contentMax,
  ultrawideMinAspect: data.ultrawideMinAspect,
  foldableMinAspect: data.foldableMinAspect,
  foldableMaxAspect: data.foldableMaxAspect,
  columns: data.columns,
} as const;
