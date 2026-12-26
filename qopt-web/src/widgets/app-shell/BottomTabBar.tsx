import { NavLink, useLocation } from 'react-router';
import { paths } from '@/shared/config/routes';
import { cx } from '@/shared/lib/cx';
import { Icon } from '@/shared/ui';
import { tabItems, tabName, useNavItems } from './nav-items';
import styles from './BottomTabBar.module.css';

/**
 * Mobile navigation (ADR 0014): at most five destinations in the thumb zone at the bottom of the screen. Below
 * 360 px with five tabs only the current tab shows its label; every tab keeps its full accessible name.
 */
export function BottomTabBar() {
  const items = tabItems(useNavItems().items);
  // The catalogue of problem types is opened from Problems and has no tab, so that tab stays marked (ADR 0084).
  const inTypes = useLocation().pathname.startsWith(paths.problemTypes);
  return (
    <nav className={styles.bar} aria-label="Sections" data-count={items.length}>
      <ul className={styles.list}>
        {items.map((item) => (
          <li key={item.label}>
            <NavLink
              to={item.to}
              className={({ isActive }) =>
                cx(styles.tab, (isActive || (inTypes && item.tour === 'problems')) && 'active')
              }
              aria-label={tabName(item)}
              data-tour={item.tour}
            >
              <Icon name={item.icon} />
              <span className={styles.label} aria-hidden="true">
                {item.shortLabel}
              </span>
            </NavLink>
          </li>
        ))}
      </ul>
    </nav>
  );
}
