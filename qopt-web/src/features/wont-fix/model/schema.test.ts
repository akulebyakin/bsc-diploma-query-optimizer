import { describe, expect, it } from 'vitest';
import { V } from '@/shared/config/messages';
import { wontFixSchema } from './schema';

const first = (reason: string) => wontFixSchema.safeParse({ reason }).error?.issues[0]?.message;

describe('"Won\'t fix" dialog (SCR-06)', () => {
  it('needs a reason of 10 to 500 characters; spaces around it do not count (V-23, V-11)', () => {
    expect(first('  too small   ')).toBe(V.V23);
    expect(first('x'.repeat(501))).toBe(V.V11(501));
    expect(wontFixSchema.parse({ reason: '  Ten rows only. ' })).toEqual({ reason: 'Ten rows only.' });
  });
});
