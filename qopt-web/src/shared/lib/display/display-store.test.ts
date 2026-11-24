import {
  applyDisplay,
  DISPLAY_DEFAULTS,
  normalizeDisplay,
  readStoredDisplay,
  useDisplayStore,
} from './display-store';

describe('display settings (SCR-15)', () => {
  afterEach(() => {
    document.documentElement.removeAttribute('data-theme');
    document.documentElement.removeAttribute('data-density');
    document.documentElement.removeAttribute('data-motion');
    document.documentElement.style.removeProperty('--display-scale');
  });

  it('starts from the system theme, 100 %, comfortable density and the system motion setting', () => {
    expect(DISPLAY_DEFAULTS).toEqual({ scale: 1, theme: 'system', density: 'comfortable', motion: 'system' });
    expect(useDisplayStore.getState()).toMatchObject(DISPLAY_DEFAULTS);
  });

  it('keeps the text size between 90 and 150 % in steps of 10', () => {
    expect(normalizeDisplay({ scale: 2 }).scale).toBe(1.5);
    expect(normalizeDisplay({ scale: 0.5 }).scale).toBe(0.9);
    expect(normalizeDisplay({ scale: 1.23 }).scale).toBe(1.2);
    expect(normalizeDisplay({ scale: 'big' }).scale).toBe(1);
  });

  it('replaces unknown values with the defaults', () => {
    expect(normalizeDisplay({ theme: 'sepia', density: 'tiny', motion: 'fast' })).toEqual(DISPLAY_DEFAULTS);
    expect(normalizeDisplay(null)).toEqual(DISPLAY_DEFAULTS);
  });

  it('writes the settings to the root element, where the tokens read them', () => {
    applyDisplay({ scale: 1.3, theme: 'dark', density: 'compact', motion: 'reduce' });
    const root = document.documentElement;
    expect(root.dataset.theme).toBe('dark');
    expect(root.dataset.density).toBe('compact');
    expect(root.dataset.motion).toBe('reduce');
    expect(root.style.getPropertyValue('--display-scale')).toBe('1.3');
  });

  it('removes the attributes for the defaults, so the system settings apply', () => {
    applyDisplay({ scale: 1.3, theme: 'dark', density: 'compact', motion: 'reduce' });
    applyDisplay(DISPLAY_DEFAULTS);
    const root = document.documentElement;
    expect(root.hasAttribute('data-theme')).toBe(false);
    expect(root.hasAttribute('data-density')).toBe(false);
    expect(root.hasAttribute('data-motion')).toBe(false);
    expect(root.style.getPropertyValue('--display-scale')).toBe('');
  });

  it('saves every change on this device', () => {
    useDisplayStore.getState().update({ scale: 1.2, density: 'compact' });
    const saved = JSON.parse(localStorage.getItem('qopt.display') ?? '{}') as { state: unknown };
    expect(saved.state).toMatchObject({ scale: 1.2, density: 'compact' });
  });

  it('resets to the defaults', () => {
    useDisplayStore.getState().update({ scale: 1.4, theme: 'light' });
    useDisplayStore.getState().reset();
    expect(useDisplayStore.getState()).toMatchObject(DISPLAY_DEFAULTS);
  });

  it('takes over the theme saved by the earlier theme switch', () => {
    localStorage.setItem('qopt.theme', JSON.stringify({ state: { choice: 'dark' }, version: 0 }));
    expect(readStoredDisplay(localStorage)).toMatchObject({ theme: 'dark', scale: 1 });
  });

  it('prefers the display settings over the old theme entry', () => {
    localStorage.setItem('qopt.theme', JSON.stringify({ state: { choice: 'dark' }, version: 0 }));
    localStorage.setItem(
      'qopt.display',
      JSON.stringify({ state: { theme: 'light', scale: 1.1 }, version: 1 }),
    );
    expect(readStoredDisplay(localStorage)).toMatchObject({ theme: 'light', scale: 1.1 });
  });
});
