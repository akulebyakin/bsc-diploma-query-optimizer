import type { Page, TestInfo } from '@playwright/test';
import type { DeviceMetadata } from '../../playwright.config';

/** Layout expectations of the running device project (playwright.config.ts). */
export function deviceOf(testInfo: TestInfo): DeviceMetadata {
  return testInfo.project.metadata as DeviceMetadata;
}

export interface Problem {
  kind: 'overflow' | 'overlap' | 'clipped' | 'target';
  what: string;
}

/**
 * Layout checks of ADR 0014, run in the page on what is rendered now:
 * - overflow: an element sticks out of the window sideways (except inside its own scroll area: code, tables);
 * - overlap: two visible texts or controls cover each other (except the fixed bars over scrolled content);
 * - clipped: text cut off by its box without an ellipsis;
 * - target: on touch screens a control smaller than 44 x 44 CSS px (inline links in sentences are exempt,
 *   as in WCAG 2.5.8). The one exception is the watch icon row: five sections share 198 px in equal columns,
 *   so its icons are 44 px high and at least 36 px wide, with no gap between them.
 * The function runs in the browser, so it uses only DOM APIs; it returns readable descriptions.
 */
export async function layoutProblems(page: Page, { touch }: { touch: boolean }): Promise<Problem[]> {
  return page.evaluate(
    ({ touch: checkTargets }) => {
      const problems: { kind: 'overflow' | 'overlap' | 'clipped' | 'target'; what: string }[] = [];
      const vw = document.documentElement.clientWidth;
      const describe = (el: Element) => {
        const text = (el.getAttribute('aria-label') ?? el.textContent).trim().replace(/\s+/g, ' ');
        const cls =
          el
            .getAttribute('class')
            ?.split(' ')[0]
            ?.replace(/_[a-z0-9]{5}$/i, '') ?? '';
        return `<${el.tagName.toLowerCase()}${cls ? `.${cls}` : ''}> "${text.slice(0, 40)}"`;
      };
      const visible = (el: Element) => {
        const style = getComputedStyle(el);
        if (style.visibility === 'hidden' || style.display === 'none' || Number(style.opacity) === 0)
          return false;
        const r = el.getBoundingClientRect();
        if (r.width < 2 || r.height < 2) return false;
        // Visually hidden helpers (clip) and the skip link outside the screen
        if (style.getPropertyValue('clip') === 'rect(0px, 0px, 0px, 0px)' || style.clipPath === 'inset(50%)')
          return false;
        if (r.bottom < 0 || r.right < 0) return false;
        // Content of a closed <details> keeps boxes while it animates shut, but it is not shown.
        const closed = el.closest('details:not([open])');
        if (closed && !el.closest('summary')) return false;
        let node: Element | null = el;
        while (node) {
          const s = getComputedStyle(node);
          if (s.display === 'none' || Number(s.opacity) === 0) return false;
          if (node.getAttribute('aria-hidden') === 'true' && node.tagName.toLowerCase() !== 'svg')
            return false;
          // Cut away completely by an ancestor that hides its overflow.
          if (node !== el && s.overflow !== 'visible') {
            const a = node.getBoundingClientRect();
            if (r.bottom <= a.top || r.top >= a.bottom || r.right <= a.left || r.left >= a.right)
              return false;
          }
          node = node.parentElement;
        }
        return true;
      };
      const scrollsSideways = (el: Element) => {
        let node = el.parentElement;
        while (node && node !== document.body) {
          const s = getComputedStyle(node);
          if (
            ['auto', 'scroll', 'hidden', 'clip'].includes(s.overflowX) &&
            node.scrollWidth > node.clientWidth
          )
            return true;
          node = node.parentElement;
        }
        return false;
      };
      // Layer: the nearest fixed or sticky ancestor (a bar), or the scrolled page (null).
      const layerOf = (el: Element): Element | null => {
        let node: Element | null = el;
        while (node) {
          const p = getComputedStyle(node).position;
          if (p === 'fixed' || p === 'sticky') return node;
          node = node.parentElement;
        }
        return null;
      };

      const interactive = Array.from(
        document.querySelectorAll<HTMLElement>(
          'a[href], button, input:not([type="hidden"]), select, textarea, summary, [role="button"], [tabindex="0"]',
        ),
      ).filter(visible);
      const texts = Array.from(document.querySelectorAll<HTMLElement>('body *')).filter(
        (el) =>
          Array.from(el.childNodes).some((n) => n.nodeType === Node.TEXT_NODE && n.textContent?.trim()) &&
          !el.closest('svg, script, style, [aria-hidden="true"]') &&
          visible(el),
      );

      // Overflow sideways
      if (document.documentElement.scrollWidth > vw + 1) {
        for (const el of [...texts, ...interactive]) {
          const r = el.getBoundingClientRect();
          if (r.right > vw + 1 && !scrollsSideways(el))
            problems.push({ kind: 'overflow', what: describe(el) });
        }
        if (!problems.length)
          problems.push({ kind: 'overflow', what: `page is ${document.documentElement.scrollWidth}px wide` });
      }

      // Clipped text
      for (const el of texts) {
        const s = getComputedStyle(el);
        const hides = ['hidden', 'clip'].includes(s.overflowX) || ['hidden', 'clip'].includes(s.overflowY);
        if (!hides || s.textOverflow === 'ellipsis' || scrollsSideways(el)) continue;
        if (el.scrollWidth > el.clientWidth + 1 || el.scrollHeight > el.clientHeight + 2)
          problems.push({ kind: 'clipped', what: describe(el) });
      }

      // Overlaps between leaves (texts and controls) that are not nested in each other
      const leaves = Array.from(new Set([...texts, ...interactive])).filter(
        (el) => !el.closest('[role="dialog"]:not([open]), dialog:not([open])'),
      );
      // Only the part that its scroll areas show: the menu's sections scroll on short screens and cover nothing.
      const shown = (el: HTMLElement) => {
        const r = el.getBoundingClientRect();
        let { left, right, top, bottom } = r;
        for (let p = el.parentElement; p && p !== document.body; p = p.parentElement) {
          const s = getComputedStyle(p);
          if (!['auto', 'scroll'].includes(s.overflowY) && !['auto', 'scroll'].includes(s.overflowX))
            continue;
          const area = p.getBoundingClientRect();
          left = Math.max(left, area.left);
          right = Math.min(right, area.right);
          top = Math.max(top, area.top);
          bottom = Math.min(bottom, area.bottom);
        }
        return { left, right, top, bottom };
      };
      const boxes = leaves.map((el) => ({ el, r: shown(el), layer: layerOf(el) }));
      for (let i = 0; i < boxes.length; i += 1) {
        for (let j = i + 1; j < boxes.length; j += 1) {
          const a = boxes[i];
          const b = boxes[j];
          if (a.el.contains(b.el) || b.el.contains(a.el)) continue;
          // Bars move over scrolled content by design; each bar is checked against content by its own test.
          if (a.layer !== b.layer) continue;
          const w = Math.min(a.r.right, b.r.right) - Math.max(a.r.left, b.r.left);
          const h = Math.min(a.r.bottom, b.r.bottom) - Math.max(a.r.top, b.r.top);
          if (w > 2 && h > 2)
            problems.push({ kind: 'overlap', what: `${describe(a.el)} x ${describe(b.el)}` });
        }
      }

      // Touch targets
      if (checkTargets) {
        for (const el of interactive) {
          // A radio or checkbox drawn by its label: the label is the target.
          const target =
            el instanceof HTMLInputElement && ['radio', 'checkbox'].includes(el.type) && el.closest('label')
              ? el.closest('label')!
              : el;
          // Inline links inside a sentence are exempt (WCAG 2.5.8).
          if (target.tagName === 'A' && target.closest('p, li > span, dd') && !target.closest('nav'))
            continue;
          const r = target.getBoundingClientRect();
          const minWidth = target.closest('[data-icon-row]') ? 35.5 : 43.5;
          if (r.width < minWidth || r.height < 43.5)
            problems.push({
              kind: 'target',
              what: `${describe(target)} ${Math.round(r.width)}x${Math.round(r.height)}`,
            });
        }
      }
      return problems.filter((p, i, all) => all.findIndex((q) => q.what === p.what) === i);
    },
    { touch },
  );
}

/** Applies the colour scheme as the operating system would. */
export async function useScheme(page: Page, scheme: 'light' | 'dark'): Promise<void> {
  await page.emulateMedia({ colorScheme: scheme, reducedMotion: 'reduce' });
}
