/** Smaller differences are browser toolbars that hide while scrolling, not a keyboard. */
const KEYBOARD_MIN_PX = 120;

interface ViewportSizes {
  layoutHeight: number;
  visualHeight: number;
  visualOffsetTop: number;
}

/** Part of the layout viewport that the on-screen keyboard covers, in CSS pixels (never negative). */
export function keyboardInset({ layoutHeight, visualHeight, visualOffsetTop }: ViewportSizes): number {
  return Math.max(0, Math.round(layoutHeight - visualHeight - visualOffsetTop));
}

/**
 * Keeps inputs and submit buttons above the on-screen keyboard (ADR 0014). The VisualViewport API tells how much
 * of the page the keyboard covers; the value goes to --keyboard-inset (sticky action bars sit on it) and
 * html[data-keyboard-open] hides the bottom tab bar. When the keyboard opens, the focused field is scrolled into
 * view. Browsers that resize the layout for the keyboard (meta viewport interactive-widget=resizes-content) report
 * 0 here and need nothing else. Returns a function that stops watching.
 */
export function startKeyboardWatch(win: Window = window): () => void {
  const viewport = win.visualViewport;
  if (!viewport) return () => undefined;
  const root = win.document.documentElement;
  let open = false;

  const update = () => {
    const inset = keyboardInset({
      layoutHeight: win.innerHeight,
      visualHeight: viewport.height,
      visualOffsetTop: viewport.offsetTop,
    });
    const nowOpen = inset >= KEYBOARD_MIN_PX;
    root.style.setProperty('--keyboard-inset', `${nowOpen ? inset : 0}px`);
    if (nowOpen) root.setAttribute('data-keyboard-open', '');
    else root.removeAttribute('data-keyboard-open');
    if (nowOpen && !open) {
      const focused = win.document.activeElement;
      if (focused instanceof HTMLElement && focused.matches('input, select, textarea, [contenteditable]'))
        focused.scrollIntoView({ block: 'nearest' });
    }
    open = nowOpen;
  };

  viewport.addEventListener('resize', update);
  viewport.addEventListener('scroll', update);
  return () => {
    viewport.removeEventListener('resize', update);
    viewport.removeEventListener('scroll', update);
  };
}
