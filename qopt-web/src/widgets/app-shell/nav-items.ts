import { homeProject, useProjectId } from '@/entities/project';
import { can, useCurrentUser } from '@/entities/session';
import { paths } from '@/shared/config/routes';
import type { TourTarget } from '@/features/product-tour';
import type { IconName } from '@/shared/ui';

export type NavCount = 'problems' | 'suggestions' | 'verifications' | 'problemTypes';

export interface NavItem {
  to: string;
  /** Section name: the same word in the sidebar, page title and breadcrumbs (3.2); the accessible name. */
  label: string;
  /** Visible label of the mobile tab bar where the full name does not fit; always part of `label` (WCAG 2.5.3). */
  shortLabel: string;
  icon: IconName;
  /** What the first-visit tour highlights for this section (ADR 0057). */
  tour?: TourTarget;
  /** Which count of useNavCounts the item shows (ADR 0061). */
  count?: NavCount;
}

/**
 * The catalogue of problem types (ADR 0084). It belongs to no project, so it stands apart in the sidebar; a phone has
 * no sixth tab for it and opens it from Problems.
 */
export const problemTypesItem: NavItem = {
  to: paths.problemTypes,
  label: 'Problem types',
  shortLabel: 'Types',
  icon: 'list',
  count: 'problemTypes',
};

/**
 * The six destinations of the main navigation (3.2), the same on every device class (ADR 0014). Administration
 * is in the list only for the Administrator (3.3), so it is hidden on every navigation pattern.
 */
export function useNavItems(): { items: NavItem[]; projectId: number | null } {
  const user = useCurrentUser();
  const routeProject = useProjectId();
  const projectId = Number.isFinite(routeProject) ? routeProject : homeProject(user?.lastProjectId);
  // Without a project (empty platform) the project sections lead to the project list (SCR-02).
  const inProject = (to: (id: number) => string) => (projectId === null ? paths.projects : to(projectId));
  const items: NavItem[] = [
    {
      to: inProject(paths.problems),
      label: 'Problems',
      shortLabel: 'Problems',
      icon: 'circle-alert',
      tour: 'problems',
      count: 'problems',
    },
    {
      to: inProject(paths.suggestions),
      label: 'Suggestions',
      shortLabel: 'Suggestions',
      icon: 'lightbulb',
      tour: 'suggestions',
      count: 'suggestions',
    },
    {
      to: inProject(paths.verifications),
      label: 'Verifications',
      shortLabel: 'Verifications',
      icon: 'flask-conical',
      tour: 'verifications',
      count: 'verifications',
    },
    {
      to: inProject(paths.versions),
      label: 'Versions',
      shortLabel: 'Versions',
      icon: 'square-split-horizontal',
    },
    {
      to: inProject((id) => `/projects/${id}/settings`),
      label: 'Project settings',
      shortLabel: 'Settings',
      icon: 'sliders-horizontal',
      tour: 'settings',
    },
  ];
  if (can(user, 'administer'))
    items.push({ to: '/admin', label: 'Administration', shortLabel: 'Admin', icon: 'users', tour: 'admin' });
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
