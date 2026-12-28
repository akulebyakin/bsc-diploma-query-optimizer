import { describe, expect, it } from 'vitest';
import { describeStatement, writeVerb } from './statement';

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

describe('writeVerb', () => {
  it.each([
    ['insert into visits (pet_id) values (?)', 'insert'],
    ['  UPDATE pets set name = ?', 'update'],
    ['select 1', null],
  ])('%s', (sql, verb) => {
    expect(writeVerb(sql)).toBe(verb);
  });
});
