import { NavLink } from 'react-router';
import { cx } from '@/shared/lib/cx';
import { Icon, IconButton } from '@/shared/ui';
import { AccountMenu } from './AccountMenu';
import { useNavItems } from './nav-items';
import { ProjectSwitcher } from './ProjectSwitcher';
import { useNavCounts } from './useNavCounts';
import styles from './Sidebar.module.css';

interface SidebarProps {
  id: string;
  className?: string;
  /** Side rail of the tablet class: icons only; labels stay as accessible names and tooltips. */
  collapsed?: boolean;
  /** Shown on the rail: expands it to labels or collapses it back (ADR 0014). */
  onToggle?: () => void;
}

/** Main menu: full sidebar on desktop, side rail on tablets (3.2, ADR 0014). */
export function Sidebar({ id, className, collapsed = false, onToggle }: SidebarProps) {
  const { items, projectId } = useNavItems();
  const counts = useNavCounts(projectId);
  return (
    <aside
      id={id}
      className={cx(styles.sidebar, collapsed && styles.collapsed, className)}
      aria-label="Main menu"
    >
      <div className={styles.top}>
        <NavLink to={items[0]?.to ?? '/'} className={styles.brand} aria-label="Query Optimizer, Problems">
          <span className={styles.mark} aria-hidden="true" />
          <span className={styles.brandText}>Query Optimizer</span>
        </NavLink>
        {onToggle ? (
          <IconButton
            icon={collapsed ? 'panel-left-open' : 'panel-left-close'}
            label={collapsed ? 'Expand menu' : 'Collapse menu'}
            aria-expanded={!collapsed}
            aria-controls={id}
            className={styles.toggle}
            onClick={onToggle}
          />
        ) : null}
      </div>
      <ProjectSwitcher projectId={projectId} />
      <nav aria-label="Sections" className={styles.sections}>
        <ul className={styles.nav}>
          {items.map((item) => (
            <li key={item.label}>
              <NavLink
                to={item.to}
                className={styles.item}
                title={collapsed ? item.label : undefined}
                data-tour={item.tour}
              >
                <Icon name={item.icon} />
                <span className={styles.label}>{item.label}</span>
                {item.count && counts[item.count] !== undefined ? (
                  <span
                    className={cx(styles.count, item.count === 'problems' && styles.badge)}
                    aria-hidden="true"
                  >
                    {counts[item.count]}
                  </span>
                ) : null}
              </NavLink>
            </li>
          ))}
        </ul>
      </nav>
      <AccountMenu />
    </aside>
  );
}
