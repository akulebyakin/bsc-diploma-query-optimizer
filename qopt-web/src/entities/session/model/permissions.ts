import type { CurrentUser, Role } from '@/shared/api/types';

/**
 * Who may do what: the role table of the UX specification, section 3.3. Rights add up when a user has several
 * roles. The server checks every action again; the client uses this to hide actions a role can never do (D10).
 */
export type Action =
  | 'verify'
  | 'cancelVerification'
  | 'decide'
  | 'registerProject'
  | 'addSnapshot'
  | 'administer'
  | 'askAssistant';

const rules: Record<Exclude<Action, 'cancelVerification'>, Role[]> = {
  verify: ['DEVELOPER', 'TECH_LEAD', 'DBA'],
  decide: ['TECH_LEAD'],
  // Keys and members of a project belong to its owner: ProjectSummary.canManage (ADR 0073).
  registerProject: ['DEVELOPER', 'TECH_LEAD', 'DBA', 'ADMINISTRATOR'],
  addSnapshot: ['DBA', 'ADMINISTRATOR'],
  administer: ['ADMINISTRATOR'],
  // Only while the server has the assistant turned on (ADR 0046); every signed-in role may ask.
  askAssistant: ['DEVELOPER', 'TECH_LEAD', 'DBA', 'ADMINISTRATOR'],
};

export function hasAnyRole(user: CurrentUser | null | undefined, roles: readonly Role[]): boolean {
  return Boolean(user && roles.some((r) => user.roles.includes(r)));
}

export function can(
  user: CurrentUser | null | undefined,
  action: Action,
  target?: { requestedBy?: string | null },
): boolean {
  if (!user) return false;
  if (action === 'cancelVerification') {
    // Tech lead: any verification; Developer and DBA: their own (3.3).
    if (user.roles.includes('TECH_LEAD')) return true;
    return hasAnyRole(user, ['DEVELOPER', 'DBA']) && target?.requestedBy === user.displayName;
  }
  return hasAnyRole(user, rules[action]);
}

export interface RouteRule {
  /** The user needs at least one of these roles; empty or missing = any signed-in user. */
  roles?: readonly Role[];
}

/** Decision of the route guard: open the page, send a guest to sign in, or show "Access denied" (SCR-14). */
export function canOpen(user: CurrentUser | null | undefined, rule: RouteRule): 'allow' | 'sign-in' | 'deny' {
  if (!user) return 'sign-in';
  if (rule.roles?.length && !hasAnyRole(user, rule.roles)) return 'deny';
  return 'allow';
}

export const roleNames: Record<Role, string> = {
  DEVELOPER: 'Developer',
  TECH_LEAD: 'Tech lead',
  DBA: 'DBA',
  ADMINISTRATOR: 'Administrator',
};
