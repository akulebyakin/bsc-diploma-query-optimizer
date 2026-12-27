import { Link, NavLink, type LinkProps } from 'react-router';
import { paths } from '@/shared/config/routes';
import { cx } from '@/shared/lib/cx';

interface SectionLinkProps extends LinkProps {
  to: string;
  className?: string;
  /** Marks the section on a page that belongs to it under another address. */
  marked?: boolean;
}

/**
 * Link to a section of the main menu. Without a project every section leads to the project list (useNavItems), so there
 * the link is never the current one: the list would mark all sections at once.
 */
export function SectionLink({ to, className, marked = false, ...rest }: SectionLinkProps) {
  if (to === paths.projects) return <Link to={to} className={className} {...rest} />;
  return (
    <NavLink
      to={to}
      className={({ isActive }) => cx(className, (isActive || marked) && 'active')}
      {...rest}
    />
  );
}
