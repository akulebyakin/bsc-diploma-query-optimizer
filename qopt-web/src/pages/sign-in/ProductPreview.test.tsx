import { render, screen } from '@testing-library/react';
import { useDisplayStore } from '@/shared/lib/display';
import { ProductPreview } from './ProductPreview';

describe('responsive product preview on the sign-in page', () => {
  it('offers three widths and tells the browser how wide it is shown', () => {
    render(<ProductPreview />);
    const img = screen.getByRole('img', { name: /Verification result page/ });
    expect(img.getAttribute('srcset')).toMatch(/-480\.webp 480w, .*-960\.webp 960w, .*-1440\.webp 1440w$/);
    expect(img).toHaveAttribute('sizes', '(width >= 64rem) min(48vw, 45rem), 0px');
    // Intrinsic size reserves the box before the file arrives (no layout shift, no distortion).
    expect(img).toHaveAttribute('width', '1440');
    expect(img).toHaveAttribute('height', '900');
    expect(img).toHaveAttribute('loading', 'lazy');
  });

  it('shows the Dark picture when the Dark theme is chosen', () => {
    useDisplayStore.getState().update({ theme: 'dark' });
    render(<ProductPreview />);
    expect(screen.getByRole('img').getAttribute('src')).toContain('verification-result-dark-960.webp');
  });
});
