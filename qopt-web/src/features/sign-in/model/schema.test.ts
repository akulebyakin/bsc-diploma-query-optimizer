import { describe, expect, it } from 'vitest';
import { signInSchema } from './schema';

const messages = (input: unknown): Record<string, string | undefined> => {
  const result = signInSchema.safeParse(input);
  return result.success
    ? {}
    : Object.fromEntries(result.error.issues.map((i) => [String(i.path[0]), i.message]));
};

describe('signInSchema (SCR-01)', () => {
  it('asks for both fields when empty (V-01, V-03)', () => {
    expect(messages({ email: '', password: '' })).toEqual({
      email: 'Enter your e-mail address.',
      password: 'Enter your password.',
    });
  });

  it('checks the e-mail format (V-02)', () => {
    expect(messages({ email: 'alex.example.org', password: 'x' })).toEqual({
      email: 'Enter the e-mail address in the format name@example.com.',
    });
  });

  it('accepts a valid e-mail with spaces around it', () => {
    expect(signInSchema.parse({ email: '  tech.lead@example.org ', password: 'x' }).email).toBe(
      'tech.lead@example.org',
    );
  });

  it('rejects e-mail addresses longer than 254 characters (V-02)', () => {
    expect(messages({ email: `${'a'.repeat(250)}@x.io`, password: 'x' }).email).toBe(
      'Enter the e-mail address in the format name@example.com.',
    );
  });
});
