import { keyboardInset, startKeyboardWatch } from './keyboard-inset';

describe('on-screen keyboard (ADR 0014)', () => {
  it('measures how much of the layout viewport the keyboard covers', () => {
    expect(keyboardInset({ layoutHeight: 844, visualHeight: 844, visualOffsetTop: 0 })).toBe(0);
    expect(keyboardInset({ layoutHeight: 844, visualHeight: 508, visualOffsetTop: 0 })).toBe(336);
    // Scrolled visual viewport: the part above it is not covered by the keyboard.
    expect(keyboardInset({ layoutHeight: 844, visualHeight: 508, visualOffsetTop: 40 })).toBe(296);
    // Pinch zoom and rounding never give a negative inset.
    expect(keyboardInset({ layoutHeight: 844, visualHeight: 900, visualOffsetTop: 0 })).toBe(0);
  });

  describe('watch', () => {
    const listeners = new Set<() => void>();
    const viewport = {
      height: 844,
      offsetTop: 0,
      addEventListener: (_: string, fn: () => void) => listeners.add(fn),
      removeEventListener: (_: string, fn: () => void) => listeners.delete(fn),
    };
    const root = document.documentElement;
    let stop: () => void = () => undefined;

    beforeEach(() => {
      listeners.clear();
      viewport.height = 844;
      Object.defineProperty(window, 'innerHeight', { configurable: true, value: 844 });
      Object.defineProperty(window, 'visualViewport', { configurable: true, value: viewport });
      stop = startKeyboardWatch();
    });

    afterEach(() => {
      stop();
      root.removeAttribute('data-keyboard-open');
      root.style.removeProperty('--keyboard-inset');
    });

    const keyboard = (height: number) => {
      viewport.height = 844 - height;
      listeners.forEach((fn) => fn());
    };

    it('writes the inset to --keyboard-inset and marks the page while the keyboard is open', () => {
      keyboard(336);
      expect(root.style.getPropertyValue('--keyboard-inset')).toBe('336px');
      expect(root).toHaveAttribute('data-keyboard-open');
      keyboard(0);
      expect(root.style.getPropertyValue('--keyboard-inset')).toBe('0px');
      expect(root).not.toHaveAttribute('data-keyboard-open');
    });

    it('ignores small changes such as a browser toolbar that hides', () => {
      keyboard(60);
      expect(root).not.toHaveAttribute('data-keyboard-open');
    });

    it('scrolls the focused field into view when the keyboard opens', () => {
      const input = document.createElement('input');
      document.body.append(input);
      const scroll = vi.fn();
      input.scrollIntoView = scroll;
      input.focus();
      keyboard(336);
      expect(scroll).toHaveBeenCalledWith({ block: 'nearest' });
      input.remove();
    });

    it('stops listening when stopped', () => {
      stop();
      keyboard(336);
      expect(root).not.toHaveAttribute('data-keyboard-open');
    });
  });
});
