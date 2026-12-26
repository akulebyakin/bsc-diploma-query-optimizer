import { describe, expect, it } from 'vitest';
import type { ProblemDetail } from '@/shared/api/types';
import { describeStatement, headline } from './model';

describe('describeStatement', () => {
  it.each([
    ['select v.id from visits v where v.pet_id = ?', 'visits', 'pet_id'],
    ['select v1_0.id from public.visits v1_0 where v1_0.pet_id in (?, ?)', 'visits', 'pet_id'],
    ['select "o"."id" from "owners" "o" where "o"."last_name" like ?', 'owners', 'last_name'],
    ['update pets set name = ? where id = ?', 'pets', 'id'],
    ['insert into visits (pet_id, id) values (?, ?)', 'visits', null],
    ["select nextval('visits_seq')", null, null],
  ])('%s', (sql, table, by) => {
    expect(describeStatement(sql)).toEqual({ table, by });
  });
});

describe('headline', () => {
  const p = { title: 'Title of the server', query: 'select 1', facts: [] } as unknown as ProblemDetail;
  it.each<[Partial<ProblemDetail>, string]>([
    [
      { type: 'CHATTY_REQUEST', measure: { value: 44, unit: 'QUERIES' } },
      'One request runs 44 database queries',
    ],
    [
      { type: 'REPEATED_QUERY', measure: { value: 22, unit: 'TIMES' } },
      'The same query runs 22 times in one request',
    ],
    [
      { type: 'N_PLUS_ONE', query: 'update pets set name = ?', measure: { value: 10, unit: 'TIMES' } },
      'The same update runs 10 times in one request',
    ],
    [
      { type: 'WRITE_ONE_BY_ONE', measure: { value: 30, unit: 'TIMES' } },
      '30 rows are written one by one in one request',
    ],
    [
      { type: 'SEQUENCE_PER_ROW', measure: { value: 30, unit: 'TIMES' } },
      'One request asks for new ids 30 times',
    ],
    [
      { type: 'PAGE_COUNT_SCAN', measure: { value: 120000, unit: 'ROWS' } },
      'Every page view counts 120,000 rows',
    ],
    [
      { type: 'UNBOUNDED_RESULT', measure: { value: 5000, unit: 'ROWS' } },
      'One query returns about 5,000 rows',
    ],
    [
      { type: 'HELD_CONNECTION', measure: { value: 1510, unit: 'MILLISECONDS' } },
      'A connection is held for 1.5 s with almost no SQL',
    ],
    [
      { type: 'ROWS_READ_AGAIN', measure: { value: 400, unit: 'ROWS' } },
      'Every run reads the same 400 rows again',
    ],
    [{ type: 'DUPLICATE_INDEX' }, 'Title of the server'],
    [{ type: 'CHATTY_REQUEST' }, 'Title of the server'],
  ])('%o', (part, expected) => {
    expect(headline({ ...p, ...part })).toBe(expected);
  });
});
