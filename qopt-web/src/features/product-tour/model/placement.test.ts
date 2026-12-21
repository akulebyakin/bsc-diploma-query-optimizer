import { describe, expect, it } from 'vitest';
import { placeCard } from './placement';

const viewport = { width: 1440, height: 900 };
const card = { width: 336, height: 200 };

describe('placeCard', () => {
  it('centres the card when nothing is highlighted', () => {
    expect(placeCard(null, card, viewport)).toEqual({ top: 350, left: 552 });
  });

  it('puts the card to the right of a sidebar item', () => {
    expect(placeCard({ top: 120, left: 8, width: 184, height: 32 }, card, viewport)).toEqual({
      top: 120,
      left: 204,
    });
  });

  it('puts the card above a bottom tab on a phone', () => {
    const phone = { width: 390, height: 844 };
    const tab = { top: 788, left: 78, width: 78, height: 56 };
    const place = placeCard(tab, { width: 374, height: 220 }, phone);
    expect(place.top).toBe(788 - 12 - 220);
    expect(place.left).toBe(8);
  });

  it('puts the card below a top bar element on a phone', () => {
    const phone = { width: 390, height: 844 };
    const place = placeCard({ top: 8, left: 48, width: 280, height: 40 }, { width: 374, height: 220 }, phone);
    expect(place).toEqual({ top: 60, left: 8 });
  });
});
