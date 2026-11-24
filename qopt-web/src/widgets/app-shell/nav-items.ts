import { lastProject, useProjectId } from '@/entities/project';
import { can, useCurrentUser } from '@/entities/session';
import { paths } from '@/shared/config/routes';
import type { IconName } from '@/shared/ui';

export interface NavItem {
  to: string;
  /** Section name: the same word in the sidebar, page title and breadcrumbs (3.2); the accessible name. */
  label: string;
  /** Visible label of the mobile tab bar where the full name does not fit; always part of `label` (WCAG 2.5.3). */
  shortLabel: string;
  icon: IconName;
}

/**
 * The five destinations of the main navigation (3.2), the same on every device class (ADR 0014). Administration
 * is in the list only for the Administrator (3.3), so it is hidden on every navigation pattern.
 */
export function useNavItems(): { items: NavItem[]; projectId: number } {
  const user = useCurrentUser();
  const routeProject = useProjectId();
  const projectId = Number.isFinite(routeProject) ? routeProject : (lastProject() ?? 1);
  const items: NavItem[] = [
    { to: paths.problems(projectId), label: 'Problems', shortLabel: 'Problems', icon: 'circle-alert' },
    { to: paths.suggestions(projectId), label: 'Suggestions', shortLabel: 'Suggestions', icon: 'lightbulb' },
    {
      to: paths.verifications(projectId),
      label: 'Verifications',
      shortLabel: 'Verifications',
      icon: 'flask-conical',
    },
    {
      to: `/projects/${projectId}/settings`,
      label: 'Project settings',
      shortLabel: 'Settings',
      icon: 'sliders-horizontal',
    },
  ];
  if (can(user, 'administer'))
    items.push({ to: '/admin', label: 'Administration', shortLabel: 'Admin', icon: 'users' });
  return { items, projectId };
}

/**
 * Accessible name of a tab: the section name, starting with the visible word when the visible label is not a
 * whole word of it ("Admin, Administration"), so voice control users can say what they see (WCAG 2.5.3).
 */
export function tabName(item: NavItem): string {
  const words = item.label.toLowerCase().split(' ');
  return words.includes(item.shortLabel.toLowerCase()) ? item.label : `${item.shortLabel}, ${item.label}`;
}
