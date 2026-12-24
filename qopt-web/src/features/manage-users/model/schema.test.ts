import { describe, expect, it } from 'vitest';
import { V } from '@/shared/config/messages';
import { addUserSchema } from './schema';

function passwordErrors(temporaryPassword: string): string[] {
  const result = addUserSchema.safeParse({
    email: 'new.dev@example.org',
    fullName: 'Nina Ivanova',
    roles: ['DEVELOPER'],
    temporaryPassword,
  });
  return result.success ? [] : result.error.issues.map((issue) => issue.message);
}

describe('addUserSchema, V-15 (password policy, ADR 0072)', () => {
  it.each(['abcdef!', 'A-12345', 'пароль z.'])('accepts %s', (password) => {
    expect(passwordErrors(password)).toEqual([]);
  });

  it.each([
    ['6 characters', 'abcde!'],
    ['no symbol', 'abcdefg1'],
    ['no Latin letter', '1234567!'],
    ['only Cyrillic letters', 'пароль!!'],
  ])('refuses a password with %s', (_, password) => {
    expect(passwordErrors(password)).toContain(V.V15);
  });
});
