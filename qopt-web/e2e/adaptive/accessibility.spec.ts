import AxeBuilder from '@axe-core/playwright';
import { expect, test } from '@playwright/test';
import { deviceOf, useScheme } from './checks';
import { openScreen, screens } from './screens';

// WCAG 2.2 AA (including colour contrast 1.4.3 and 1.4.11) on every key screen of the three design variants,
// in Light and Dark (D20, ADR 0014).
for (const scheme of ['light', 'dark'] as const) {
  for (const screen of screens) {
    test(`${screen.name} meets WCAG 2.2 AA in ${scheme}`, async ({ page }, info) => {
      test.skip(!deviceOf(info).variant, 'checked on the Mobile, Tablet and Desktop variants');
      await useScheme(page, scheme);
      await openScreen(page, screen);
      const result = await new AxeBuilder({ page })
        .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'])
        .analyze();
      expect(
        result.violations.map((v) => `${v.id}: ${v.nodes.map((n) => n.target.join(' ')).join(', ')}`),
      ).toEqual([]);
    });
  }
}
