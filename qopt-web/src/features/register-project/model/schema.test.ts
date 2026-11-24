import { describe, expect, it } from 'vitest';
import { projectNameSchema } from './schema';

const message = (name: string) => {
  const r = projectNameSchema.safeParse({ name });
  return r.success ? null : r.error.issues[0]?.message;
};

describe('projectNameSchema (SCR-03)', () => {
  it('asks for a name when empty (V-04)', () => {
    expect(message('')).toBe('Enter a project name.');
  });

  it('treats spaces only as empty (V-04)', () => {
    expect(message('    ')).toBe('Enter a project name.');
  });

  it('accepts exactly 100 characters', () => {
    expect(message('a'.repeat(100))).toBeNull();
  });

  it('names the current length when the name is too long (V-05)', () => {
    expect(message('a'.repeat(112))).toBe('Use at most 100 characters. Now: 112.');
  });

  it('trims the name before sending it', () => {
    expect(projectNameSchema.parse({ name: '  Spring PetClinic ' }).name).toBe('Spring PetClinic');
  });
});
