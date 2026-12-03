import { describe, expect, it } from 'vitest';
import type { CurrentUser, Role } from '@/shared/api/types';
import { can, canOpen } from './permissions';

const user = (...roles: Role[]): CurrentUser => ({
  id: 1,
  displayName: 'D. K.',
  email: 'd@example.org',
  roles,
});

// Role table of the UX specification, section 3.3.
describe('can (UX spec 3.3)', () => {
  it.each<[Role, boolean]>([
    ['DEVELOPER', true],
    ['TECH_LEAD', true],
    ['DBA', true],
    ['ADMINISTRATOR', false],
  ])('verify: %s -> %s', (role, expected) => {
    expect(can(user(role), 'verify')).toBe(expected);
  });

  it('lets an administrator verify when the user is also a developer (rights add up)', () => {
    expect(can(user('ADMINISTRATOR', 'DEVELOPER'), 'verify')).toBe(true);
  });

  it.each<[Role, boolean]>([
    ['DEVELOPER', false],
    ['TECH_LEAD', true],
    ['DBA', false],
    ['ADMINISTRATOR', false],
  ])('decide: %s -> %s', (role, expected) => {
    expect(can(user(role), 'decide')).toBe(expected);
  });

  it('allows registering projects, new access keys and administration only to administrators', () => {
    for (const action of ['registerProject', 'createAccessKey', 'administer'] as const) {
      expect(can(user('ADMINISTRATOR'), action)).toBe(true);
      expect(can(user('DEVELOPER', 'TECH_LEAD', 'DBA'), action)).toBe(false);
    }
  });

  it.each<Role>(['DEVELOPER', 'TECH_LEAD', 'DBA', 'ADMINISTRATOR'])('askAssistant: %s -> true', (role) => {
    expect(can(user(role), 'askAssistant')).toBe(true);
  });

  it('allows adding database copies only to a DBA', () => {
    expect(can(user('DBA'), 'addSnapshot')).toBe(true);
    expect(can(user('ADMINISTRATOR'), 'addSnapshot')).toBe(false);
  });

  it('lets a tech lead cancel any verification and others only their own', () => {
    expect(can(user('TECH_LEAD'), 'cancelVerification', { requestedBy: 'X. Y.' })).toBe(true);
    expect(can(user('DEVELOPER'), 'cancelVerification', { requestedBy: 'D. K.' })).toBe(true);
    expect(can(user('DEVELOPER'), 'cancelVerification', { requestedBy: 'X. Y.' })).toBe(false);
    expect(can(user('ADMINISTRATOR'), 'cancelVerification', { requestedBy: 'D. K.' })).toBe(false);
  });

  it('denies everything to a guest', () => {
    expect(can(null, 'verify')).toBe(false);
    expect(can(null, 'administer')).toBe(false);
  });
});

describe('canOpen (route guard rule)', () => {
  it('sends a guest to sign in', () => {
    expect(canOpen(null, {})).toBe('sign-in');
  });

  it('lets any signed-in user open pages without a role rule', () => {
    expect(canOpen(user('DBA'), {})).toBe('allow');
  });

  it('denies Administration to users without the Administrator role', () => {
    expect(canOpen(user('TECH_LEAD', 'DEVELOPER'), { roles: ['ADMINISTRATOR'] })).toBe('deny');
    expect(canOpen(user('ADMINISTRATOR'), { roles: ['ADMINISTRATOR'] })).toBe('allow');
  });
});
