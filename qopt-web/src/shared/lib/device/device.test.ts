import { act, renderHook } from '@testing-library/react';
import { describeDevice, type DeviceSignals } from './describe-device';
import { useDevice } from './use-device';

const base: DeviceSignals = {
  width: 1440,
  height: 900,
  pixelRatio: 1,
  pointer: 'fine',
  hover: true,
  colorScheme: 'light',
  reducedMotion: false,
  contrast: 'no-preference',
  segments: 1,
};
const at = (width: number, height: number, extra: Partial<DeviceSignals> = {}) =>
  describeDevice({ ...base, width, height, ...extra });

describe('describeDevice (ADR 0014)', () => {
  it.each([
    [198, 242, 'watch', 'icon-row', 1],
    [320, 568, 'mobile', 'tab-bar', 1],
    [393, 659, 'mobile', 'tab-bar', 1],
    [599, 900, 'mobile', 'tab-bar', 1],
    [600, 960, 'tablet', 'rail', 1],
    [834, 1194, 'tablet', 'rail', 1],
    [1023, 768, 'tablet', 'rail', 1],
    [1024, 768, 'desktop', 'sidebar', 2],
    [1440, 900, 'desktop', 'sidebar', 2],
    [1919, 1080, 'desktop', 'sidebar', 2],
    [1920, 1080, 'large', 'sidebar', 2],
    [3840, 2160, 'large', 'sidebar', 2],
  ] as const)('%i x %i is %s with %s and %i pane(s)', (w, h, widthClass, navigation, panes) => {
    const device = at(w, h);
    expect(device.widthClass).toBe(widthClass);
    expect(device.navigation).toBe(navigation);
    expect(device.panes).toBe(panes);
  });

  it('gives a 21:9 screen three panes', () => {
    const device = at(3440, 1440);
    expect(device.ultrawide).toBe(true);
    expect(device.panes).toBe(3);
  });

  it('keeps 16:9 and 16:10 large screens at two panes', () => {
    expect(at(2560, 1440).ultrawide).toBe(false);
    expect(at(1920, 1200).panes).toBe(2);
  });

  it('splits an unfolded foldable into two panes', () => {
    const unfolded = at(928, 1004);
    expect(unfolded.foldable).toBe(true);
    expect(unfolded.navigation).toBe('rail');
    expect(unfolded.panes).toBe(2);
  });

  it('treats two viewport segments as a foldable at any width', () => {
    expect(at(1200, 800, { segments: 2 }).foldable).toBe(true);
  });

  it('does not treat a portrait tablet as a foldable', () => {
    expect(at(834, 1194).foldable).toBe(false);
    expect(at(810, 1080).foldable).toBe(false);
  });

  it('reports orientation and aspect ratio', () => {
    expect(at(844, 390).orientation).toBe('landscape');
    expect(at(390, 844).orientation).toBe('portrait');
    expect(at(3440, 1440).aspectRatio).toBeCloseTo(2.39, 2);
  });

  it('puts a landscape phone on the rail, so the tab bar does not take its short height', () => {
    const phone = at(734, 343, { pointer: 'coarse', hover: false });
    expect(phone.widthClass).toBe('tablet');
    expect(phone.navigation).toBe('rail');
  });

  it('marks touch input from a coarse pointer or a missing hover', () => {
    expect(at(393, 659, { pointer: 'coarse', hover: false }).touch).toBe(true);
    expect(at(1440, 900).touch).toBe(false);
  });

  it('passes the user preferences through', () => {
    const device = at(1440, 900, {
      colorScheme: 'dark',
      reducedMotion: true,
      contrast: 'more',
      pixelRatio: 2,
    });
    expect(device).toMatchObject({
      colorScheme: 'dark',
      reducedMotion: true,
      contrast: 'more',
      pixelRatio: 2,
    });
  });
});

describe('useDevice', () => {
  const listeners = new Map<string, Set<() => void>>();
  const matches = new Map<string, boolean>();

  beforeEach(() => {
    listeners.clear();
    matches.clear();
    vi.spyOn(window, 'matchMedia').mockImplementation(
      (query: string) =>
        ({
          get matches() {
            return matches.get(query) ?? false;
          },
          media: query,
          onchange: null,
          addEventListener: (_: string, fn: () => void) => {
            const set = listeners.get(query) ?? new Set();
            set.add(fn);
            listeners.set(query, set);
          },
          removeEventListener: (_: string, fn: () => void) => listeners.get(query)?.delete(fn),
          addListener: () => undefined,
          removeListener: () => undefined,
          dispatchEvent: () => false,
        }) as unknown as MediaQueryList,
    );
    resize(1440, 900);
  });

  afterEach(() => vi.restoreAllMocks());

  function resize(width: number, height: number) {
    Object.defineProperty(window, 'innerWidth', { configurable: true, value: width });
    Object.defineProperty(window, 'innerHeight', { configurable: true, value: height });
  }

  it('reads the window and the media features', () => {
    matches.set('(prefers-color-scheme: dark)', true);
    matches.set('(pointer: coarse)', true);
    resize(393, 659);
    const { result } = renderHook(() => useDevice());
    expect(result.current).toMatchObject({
      widthClass: 'mobile',
      navigation: 'tab-bar',
      colorScheme: 'dark',
      pointer: 'coarse',
      touch: true,
    });
  });

  it('rebuilds the description when the window is resized', () => {
    const { result } = renderHook(() => useDevice());
    expect(result.current.navigation).toBe('sidebar');
    act(() => {
      resize(834, 1194);
      window.dispatchEvent(new Event('resize'));
    });
    expect(result.current.navigation).toBe('rail');
  });

  it('follows a change of a media feature without a resize', () => {
    const { result } = renderHook(() => useDevice());
    expect(result.current.reducedMotion).toBe(false);
    act(() => {
      matches.set('(prefers-reduced-motion: reduce)', true);
      listeners.get('(prefers-reduced-motion: reduce)')?.forEach((fn) => fn());
    });
    expect(result.current.reducedMotion).toBe(true);
  });

  it('returns the same object while nothing changes, so consumers do not rerender', () => {
    const { result, rerender } = renderHook(() => useDevice());
    const first = result.current;
    rerender();
    act(() => {
      window.dispatchEvent(new Event('resize'));
    });
    expect(result.current).toBe(first);
  });
});
