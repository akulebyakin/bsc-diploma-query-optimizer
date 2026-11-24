import { create } from 'zustand';
import { createJSONStorage, persist } from 'zustand/middleware';

export type ThemeChoice = 'system' | 'light' | 'dark';
export type Density = 'comfortable' | 'compact';
export type MotionChoice = 'system' | 'reduce';

/** SCR-15 Display settings (ADR 0014). A preference of this device, not personal data. */
export interface DisplaySettings {
  /** Text and layout size, 0.9 to 1.5 (90 to 150 %). */
  scale: number;
  theme: ThemeChoice;
  density: Density;
  motion: MotionChoice;
}

export const DISPLAY_DEFAULTS: DisplaySettings = {
  scale: 1,
  theme: 'system',
  density: 'comfortable',
  motion: 'system',
};

export const SCALE_MIN = 0.9;
export const SCALE_MAX = 1.5;
export const SCALE_STEP = 0.1;
const STORAGE_KEY = 'qopt.display';
const LEGACY_THEME_KEY = 'qopt.theme';

const oneOf = <T extends string>(value: unknown, allowed: readonly T[], fallback: T): T =>
  allowed.includes(value as T) ? (value as T) : fallback;

/** Accepts anything read from storage and returns valid settings; unknown values become the defaults. */
export function normalizeDisplay(raw: unknown): DisplaySettings {
  const value = (raw && typeof raw === 'object' ? raw : {}) as Record<string, unknown>;
  const scale =
    typeof value.scale === 'number' && Number.isFinite(value.scale)
      ? Math.round(Math.min(SCALE_MAX, Math.max(SCALE_MIN, value.scale)) * 10) / 10
      : DISPLAY_DEFAULTS.scale;
  return {
    scale,
    theme: oneOf(value.theme, ['system', 'light', 'dark'], DISPLAY_DEFAULTS.theme),
    density: oneOf(value.density, ['comfortable', 'compact'], DISPLAY_DEFAULTS.density),
    motion: oneOf(value.motion, ['system', 'reduce'], DISPLAY_DEFAULTS.motion),
  };
}

function parseState(text: string | null): Record<string, unknown> | null {
  if (!text) return null;
  try {
    const parsed = JSON.parse(text) as { state?: unknown };
    return parsed.state && typeof parsed.state === 'object'
      ? (parsed.state as Record<string, unknown>)
      : null;
  } catch {
    return null;
  }
}

/** Saved settings, or the theme saved by the earlier theme switch (`qopt.theme`), or the defaults. */
export function readStoredDisplay(storage: Pick<Storage, 'getItem'>): DisplaySettings {
  const saved = parseState(storage.getItem(STORAGE_KEY));
  if (saved) return normalizeDisplay(saved);
  const legacy = parseState(storage.getItem(LEGACY_THEME_KEY));
  return normalizeDisplay({ theme: legacy?.choice });
}

/**
 * Writes the settings to <html>, where tokens.css and global.css read them: data-theme, data-density,
 * data-motion and --display-scale. Defaults remove the attribute, so the system settings apply.
 */
export function applyDisplay(settings: DisplaySettings, root: HTMLElement = document.documentElement): void {
  const set = (name: string, value: string | null) =>
    value === null ? root.removeAttribute(name) : root.setAttribute(name, value);
  set('data-theme', settings.theme === 'system' ? null : settings.theme);
  set('data-density', settings.density === 'comfortable' ? null : settings.density);
  set('data-motion', settings.motion === 'system' ? null : settings.motion);
  if (settings.scale === 1) root.style.removeProperty('--display-scale');
  else root.style.setProperty('--display-scale', String(settings.scale));
}

interface DisplayState extends DisplaySettings {
  update: (change: Partial<DisplaySettings>) => void;
  reset: () => void;
}

const initial = typeof localStorage === 'undefined' ? DISPLAY_DEFAULTS : readStoredDisplay(localStorage);

export const useDisplayStore = create<DisplayState>()(
  persist(
    (set, get): DisplayState => ({
      ...initial,
      update: (change: Partial<DisplaySettings>) => set(normalizeDisplay({ ...pick(get()), ...change })),
      reset: () => set(DISPLAY_DEFAULTS),
    }),
    {
      name: STORAGE_KEY,
      version: 1,
      storage: createJSONStorage(() => localStorage),
      partialize: (state: DisplayState) => pick(state),
      merge: (persisted, current) => ({ ...current, ...normalizeDisplay(persisted) }),
    },
  ),
);

function pick(state: DisplaySettings): DisplaySettings {
  return { scale: state.scale, theme: state.theme, density: state.density, motion: state.motion };
}
