import { useLocation } from 'react-router';
import { paths } from '@/shared/config/routes';
import { Icon } from '@/shared/ui';
import { belongsTo, tabItems, tabName, useNavItems } from './nav-items';
import { SectionLink } from './SectionLink';
import styles from './BottomTabBar.module.css';

/**
 * Mobile navigation (ADR 0014): at most six destinations in the thumb zone at the bottom of the screen. Below
 * 448 px only the current tab shows its label; every tab keeps its full accessible name.
 */
export function BottomTabBar() {
  const items = tabItems(useNavItems().items);
  // The catalogue of problem types is opened from Problems and has no tab, so that tab stays marked (ADR 0084).
  const { pathname } = useLocation();
  const inTypes = pathname.startsWith(paths.problemTypes);
  return (
    <nav className={styles.bar} aria-label="Sections" data-count={items.length}>
      <ul className={styles.list}>
        {items.map((item) => (
          <li key={item.label}>
            <SectionLink
              to={item.to}
              className={styles.tab}
              marked={(inTypes && item.tour === 'problems') || belongsTo(item, pathname)}
              aria-label={tabName(item)}
              data-tour={item.tour}
            >
              <Icon name={item.icon} />
              <span className={styles.label} aria-hidden="true">
                {item.shortLabel}
              </span>
            </SectionLink>
          </li>
        ))}
      </ul>
    </nav>
  );
}
