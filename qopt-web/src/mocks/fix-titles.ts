import type { ProblemType } from '@/shared/api/types';

/** What to change in the code for a problem without a suggestion, as the server words it (ADR 0111). */
export const fixTitles: Record<ProblemType, string> = {
  N_PLUS_ONE: 'Load the rows in one query',
  FULL_SCAN: 'Make the search use an index',
  REPEATED_QUERY: 'Run the query once and reuse its result',
  CHATTY_REQUEST: 'Send fewer queries',
  WRITE_ONE_BY_ONE: 'Write the rows in batches',
  SEQUENCE_PER_ROW: 'Take ids in blocks',
  PAGE_COUNT_SCAN: 'Do not count all rows for a page',
  UNBOUNDED_RESULT: 'Add pagination',
  DUPLICATE_INDEX: 'Drop the duplicate index',
  EAGER_FETCH: 'Load the association only when it is used',
  IN_MEMORY_PAGINATION: 'Cut the page in the database',
  OPEN_SESSION_IN_VIEW: 'Switch off Open Session in View',
  HELD_CONNECTION: 'Move the slow work out of the transaction',
  ROWS_READ_AGAIN: 'Skip rows that were read before',
  FK_WITHOUT_INDEX: 'Add an index for the foreign key',
};
