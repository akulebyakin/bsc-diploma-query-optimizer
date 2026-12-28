import { homeProject, useProjectId } from '@/entities/project';
import { can, useCurrentUser } from '@/entities/session';
import { paths } from '@/shared/config/routes';
import type { TourTarget } from '@/features/product-tour';
import type { IconName } from '@/shared/ui';

export type NavCount = 'problems' | 'fixPlan' | 'fixed' | 'problemTypes';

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
 * no tab for it and opens it from Problems.
 */
export const problemTypesItem: NavItem = {
  to: paths.problemTypes,
  label: 'Problem types',
  shortLabel: 'Types',
  icon: 'list',
  count: 'problemTypes',
};

/**
 * The destinations of the main navigation (3.2), the same on every device class (ADR 0014). Administration is in the
 * list only for the Administrator (3.3); a phone then has no room for "Fixed" (tabItems, ADR 0110).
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
      to: inProject(paths.fixPlan),
      label: 'Fix plan',
      shortLabel: 'Fix plan',
      icon: 'list-checks',
      tour: 'fix-plan',
      count: 'fixPlan',
    },
    {
      to: inProject(paths.fixed),
      label: 'Fixed',
      shortLabel: 'Fixed',
      icon: 'circle-check',
      count: 'fixed',
    },
    { to: inProject(paths.live), label: 'Live', shortLabel: 'Live', icon: 'clock' },
    {
      to: inProject(paths.versions),
      label: 'Versions',
      shortLabel: 'Versions',
      icon: 'square-split-horizontal',
    },
    {
      to: inProject(paths.settings),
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

/** The section a page without its own menu item belongs to: a test to Problems, the report to the Fix plan. */
export function belongsTo(item: NavItem, pathname: string): boolean {
  if (item.count === 'problems') return /^\/projects\/\d+\/(suggestions|verifications)\//.test(pathname);
  return item.count === 'fixPlan' && /^\/projects\/\d+\/report$/.test(pathname);
}

/** At most six tabs fit on a phone or a watch: an administrator opens "Fixed" from the fix plan there. */
export function tabItems(items: NavItem[]): NavItem[] {
  return items.length > 6 ? items.filter((item) => item.count !== 'fixed') : items;
}

/**
 * Accessible name of a tab: the section name, starting with the visible word when the visible label is not made
 * of whole words of it ("Admin, Administration"), so voice control users can say what they see (WCAG 2.5.3).
 */
export function tabName(item: NavItem): string {
  const label = ` ${item.label.toLowerCase()} `;
  return label.includes(` ${item.shortLabel.toLowerCase()} `)
    ? item.label
    : `${item.shortLabel}, ${item.label}`;
}
