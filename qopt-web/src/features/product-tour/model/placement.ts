export interface Box {
  top: number;
  left: number;
  width: number;
  height: number;
}

export interface Size {
  width: number;
  height: number;
}

const GAP = 12;
const MARGIN = 8;

const clamp = (value: number, min: number, max: number) => Math.min(Math.max(value, min), Math.max(min, max));

/**
 * Where the tour card goes next to the highlighted element: to its right (sidebar), below it (top bar), above it
 * (bottom tab bar) or to its left; in the middle of the screen when there is no element or no room.
 */
export function placeCard(target: Box | null, card: Size, viewport: Size): { top: number; left: number } {
  const centered = {
    top: Math.max(MARGIN, (viewport.height - card.height) / 2),
    left: Math.max(MARGIN, (viewport.width - card.width) / 2),
  };
  if (!target) return centered;
  const right = target.left + target.width;
  const bottom = target.top + target.height;
  const alignTop = clamp(target.top, MARGIN, viewport.height - card.height - MARGIN);
  const alignLeft = clamp(
    target.left + target.width / 2 - card.width / 2,
    MARGIN,
    viewport.width - card.width - MARGIN,
  );
  if (right + GAP + card.width <= viewport.width - MARGIN) return { top: alignTop, left: right + GAP };
  if (bottom + GAP + card.height <= viewport.height - MARGIN) return { top: bottom + GAP, left: alignLeft };
  if (target.top - GAP - card.height >= MARGIN)
    return { top: target.top - GAP - card.height, left: alignLeft };
  if (target.left - GAP - card.width >= MARGIN)
    return { top: alignTop, left: target.left - GAP - card.width };
  return centered;
}
