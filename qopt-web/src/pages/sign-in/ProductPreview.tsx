import { env } from '@/shared/config/env';
import { useDevice } from '@/shared/lib/device';
import { useDisplayStore } from '@/shared/lib/display';
import styles from './SignInPage.module.css';

const WIDTHS = [480, 960, 1440] as const;

/**
 * Picture of a verification result next to the sign-in form on wide screens (ADR 0014). The browser picks the
 * file from srcset and sizes (480, 960 or 1440 px wide, WebP) for the space and the pixel ratio; the box keeps the
 * 16:10 ratio, so nothing jumps or stretches while it loads. Light or Dark follows the chosen theme. Lazy: phones,
 * where it is hidden, do not download it.
 */
export function ProductPreview() {
  const theme = useDisplayStore((s) => s.theme);
  const device = useDevice();
  const scheme = theme === 'system' ? device.colorScheme : theme;
  const src = (width: number) => `${env.basePath}images/verification-result-${scheme}-${width}.webp`;
  return (
    <figure className={styles.preview}>
      <img
        src={src(960)}
        srcSet={WIDTHS.map((w) => `${src(w)} ${w}w`).join(', ')}
        sizes="(width >= 64rem) min(48vw, 45rem), 0px"
        width={1440}
        height={900}
        loading="lazy"
        decoding="async"
        alt="Verification result page: the verdict Improves with the measured time before and after the change."
      />
      <figcaption>Every suggestion is tested on a copy of your database before you decide.</figcaption>
    </figure>
  );
}
