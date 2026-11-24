import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { breakpoints } from './breakpoints';

// Read as files: the test transform of Vitest empties stylesheets. Tests run from the qopt-web folder.
const read = (file: string) => readFileSync(resolve(process.cwd(), 'src/shared/styles', file), 'utf8');
const css = read('breakpoints.css');
const tokens = read('tokens.css');
const rem = (px: number) => `${px / 16}rem`;

// The breakpoints exist twice: as data for scripts and Figma (breakpoints.json) and as custom media for CSS.
// This test fails when one copy changes without the other.
describe('breakpoints shared by CSS and scripts', () => {
  it('uses the JSON widths in the custom media', () => {
    expect(css).toContain(`@custom-media --watch (width < ${rem(breakpoints.mobileMin)});`);
    expect(css).toContain(`@custom-media --mobile-only (width < ${rem(breakpoints.tabletMin)});`);
    expect(css).toContain(`@custom-media --tablet-up (width >= ${rem(breakpoints.tabletMin)});`);
    expect(css).toContain(`@custom-media --desktop-up (width >= ${rem(breakpoints.desktopMin)});`);
    expect(css).toContain(`@custom-media --large-up (width >= ${rem(breakpoints.largeMin)});`);
    expect(css).toContain(
      `@custom-media --ultrawide (width >= ${rem(breakpoints.largeMin)}) and (min-aspect-ratio: ${breakpoints.ultrawideMinAspect}/1);`,
    );
    expect(css).toContain('(min-aspect-ratio: 4/5) and (max-aspect-ratio: 5/4)');
    expect(4 / 5).toBe(breakpoints.foldableMinAspect);
    expect(5 / 4).toBe(breakpoints.foldableMaxAspect);
  });

  it('keeps the watch class just below the smallest mobile width', () => {
    expect(breakpoints.watchMax + 1).toBe(breakpoints.mobileMin);
  });

  it('defines the content limit of large screens in the tokens', () => {
    expect(tokens).toContain(`--size-content-max: ${breakpoints.contentMax / 16}rem;`);
  });
});
