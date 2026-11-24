import { NavLink } from 'react-router';
import { useProjectId, lastProject } from '@/entities/project';
import { can, useCurrentUser } from '@/entities/session';
import { paths } from '@/shared/config/routes';
import { cx } from '@/shared/lib/cx';
import { Icon, type IconName } from '@/shared/ui';
import { AccountMenu } from './AccountMenu';
import { ProjectSwitcher } from './ProjectSwitcher';
import styles from './Sidebar.module.css';

interface NavItem {
  to: string;
  label: string;
  icon: IconName;
  end?: boolean;
}

/** Main menu: five sections, the same words as page titles and breadcrumbs (3.2). */
export function Sidebar({ id, className }: { id: string; className?: string }) {
  const user = useCurrentUser();
  const routeProject = useProjectId();
  const projectId = Number.isFinite(routeProject) ? routeProject : (lastProject() ?? 1);
  const items: NavItem[] = [
    { to: paths.problems(projectId), label: 'Problems', icon: 'circle-alert' },
    { to: paths.suggestions(projectId), label: 'Suggestions', icon: 'lightbulb' },
    { to: paths.verifications(projectId), label: 'Verifications', icon: 'flask-conical' },
    { to: `/projects/${projectId}/settings`, label: 'Project settings', icon: 'sliders-horizontal' },
  ];
  if (can(user, 'administer')) items.push({ to: '/admin', label: 'Administration', icon: 'users' });

  return (
    <aside id={id} className={cx(styles.sidebar, className)} aria-label="Main menu">
      <NavLink to={paths.problems(projectId)} className={styles.brand}>
        <span className={styles.mark} aria-hidden="true" />
        <span className={styles.brandText}>Query Optimizer</span>
      </NavLink>
      <ProjectSwitcher projectId={projectId} />
      <nav aria-label="Sections">
        <ul className={styles.nav}>
          {items.map((item) => (
            <li key={item.label}>
              <NavLink to={item.to} className={styles.item} title={item.label}>
                <Icon name={item.icon} />
                <span className={styles.label}>{item.label}</span>
              </NavLink>
            </li>
          ))}
        </ul>
      </nav>
      <AccountMenu />
    </aside>
  );
}
