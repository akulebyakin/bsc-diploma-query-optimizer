import { describe, expect, it } from 'vitest';
import { acceptSchema, rejectSchema } from './schema';

const first = (r: { success: boolean; error?: { issues: { message: string }[] } }) =>
  r.success ? null : r.error?.issues[0]?.message;

describe('decision dialogs (SCR-09)', () => {
  it('needs a reason of at least 10 characters to reject (V-10)', () => {
    expect(first(rejectSchema.safeParse({ reason: '  too slow ' }))).toBe(
      'Write why you reject this suggestion (at least 10 characters). The team will see it.',
    );
  });

  it('limits the reason and the note to 500 characters and names the length (V-11)', () => {
    expect(first(rejectSchema.safeParse({ reason: 'x'.repeat(534) }))).toBe(
      'Use at most 500 characters. Now: 534.',
    );
    expect(first(acceptSchema.safeParse({ note: 'x'.repeat(501) }))).toBe(
      'Use at most 500 characters. Now: 501.',
    );
  });

  it('accepts without a note', () => {
    expect(acceptSchema.parse({ note: '' })).toEqual({ note: '' });
  });
});
