import { useLocation } from 'react-router';
import { Icon } from '@/shared/ui';
import { AccountMenu } from './AccountMenu';
import { belongsTo, tabItems, useNavItems } from './nav-items';
import { ProjectSwitcher } from './ProjectSwitcher';
import { SectionLink } from './SectionLink';
import styles from './TopBar.module.css';

/**
 * Top bar of phones and watches (ADR 0014): project switcher and account menu. On a watch (under 320 px) the
 * sections are an icon row here, because a bottom bar would cover most of the small screen.
 */
export function TopBar({ iconRow = false }: { iconRow?: boolean }) {
  const { items, projectId } = useNavItems();
  const { pathname } = useLocation();
  return (
    <header className={styles.bar} aria-label="Main menu">
      <div className={styles.row}>
        <span className={styles.mark} aria-hidden="true" />
        <div className={styles.project}>
          <ProjectSwitcher projectId={projectId} />
        </div>
        <AccountMenu placement="down" compact />
      </div>
      {iconRow ? (
        <nav aria-label="Sections">
          <ul className={styles.icons} data-icon-row="">
            {tabItems(items).map((item) => (
              <li key={item.label}>
                <SectionLink
                  to={item.to}
                  className={styles.icon}
                  marked={belongsTo(item, pathname)}
                  aria-label={item.label}
                  title={item.label}
                  data-tour={item.tour}
                >
                  <Icon name={item.icon} />
                </SectionLink>
              </li>
            ))}
          </ul>
        </nav>
      ) : null}
    </header>
  );
}
