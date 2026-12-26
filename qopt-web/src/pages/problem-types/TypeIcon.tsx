import type { ProblemType } from '@/shared/api';
import { cx } from '@/shared/lib/cx';
import { Icon } from '@/shared/ui';
import { typeLook } from './type-look';
import styles from './ProblemTypesPage.module.css';

/** The icon of a type on a tile of its colour; the name always stands next to it. */
export function TypeIcon({ type, large = false }: { type: ProblemType; large?: boolean }) {
  const { tone, icon } = typeLook(type);
  return (
    <span className={cx(styles.tile, large && styles.tileLarge, styles[tone])} aria-hidden="true">
      <Icon name={icon} size={large ? 20 : 16} />
    </span>
  );
}
