import { describe, expect, it } from 'vitest';
import { adviceParts } from './advice';

const show = (advice: string) => adviceParts(advice).map((p) => `${p.kind}: ${p.value.trim()}`);

describe('adviceParts', () => {
  it('takes the code out of the sentence', () => {
    expect(
      show(
        'Set @SequenceGenerator(allocationSize = 50) on VisitNote and ALTER SEQUENCE ... INCREMENT BY 50, so one call reserves 50 ids.',
      ),
    ).toEqual([
      'text: Set',
      'code: @SequenceGenerator(allocationSize = 50)',
      'text: on VisitNote and',
      'code: ALTER SEQUENCE ... INCREMENT BY 50',
      'text: so one call reserves 50 ids.',
    ]);
  });

  it('keeps bare names in the sentence and settings with a value in a block', () => {
    expect(show('Load Owner.pets with JOIN FETCH or @EntityGraph.')).toEqual([
      'text: Load',
      'name: Owner.pets',
      'text: with',
      'name: JOIN FETCH',
      'text: or',
      'name: @EntityGraph',
      'text: .',
    ]);
    expect(show('Set hibernate.order_inserts=true as well.')).toEqual([
      'text: Set',
      'code: hibernate.order_inserts=true',
      'text: as well.',
    ]);
  });

  it('shows a whole statement, and plain words as they are', () => {
    expect(show('DROP INDEX public.visits_a; then find what creates it.')).toEqual([
      'code: DROP INDEX public.visits_a',
      'text: then find what creates it.',
    ]);
    expect(show('Read the result once.')).toEqual(['text: Read the result once.']);
  });
});
