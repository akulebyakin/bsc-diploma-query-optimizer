import type { ProblemStatus, ProblemType } from '@/shared/api/types';
import type { ChipTone, IconName } from '@/shared/ui';

export const problemTypes: Record<
  ProblemType,
  { label: string; long: string; tone: ChipTone; icon: IconName }
> = {
  N_PLUS_ONE: { label: 'Repeated query', long: 'Repeated queries (N+1)', tone: 'nplusone', icon: 'repeat' },
  FULL_SCAN: { label: 'Full table scan', long: 'Full table scan', tone: 'fullscan', icon: 'table' },
  REPEATED_QUERY: { label: 'Same query again', long: 'Same query repeated', tone: 'nplusone', icon: 'copy' },
  CHATTY_REQUEST: {
    label: 'Many queries',
    long: 'Many queries per request',
    tone: 'warning',
    icon: 'database',
  },
  WRITE_ONE_BY_ONE: {
    label: 'Row-by-row writes',
    long: 'Rows written one by one',
    tone: 'warning',
    icon: 'repeat',
  },
  SEQUENCE_PER_ROW: { label: 'Id per row', long: 'One id fetch per row', tone: 'warning', icon: 'plus' },
  PAGE_COUNT_SCAN: {
    label: 'Page count',
    long: 'Count query for every page',
    tone: 'fullscan',
    icon: 'table',
  },
  UNBOUNDED_RESULT: {
    label: 'Large result',
    long: 'Query without a row limit',
    tone: 'fullscan',
    icon: 'arrow-down',
  },
  DUPLICATE_INDEX: { label: 'Duplicate index', long: 'Duplicate index', tone: 'info', icon: 'database' },
  EAGER_FETCH: { label: 'Eager association', long: 'Eager association', tone: 'nplusone', icon: 'repeat' },
  IN_MEMORY_PAGINATION: {
    label: 'Pagination in memory',
    long: 'Pagination in memory',
    tone: 'fullscan',
    icon: 'table',
  },
  OPEN_SESSION_IN_VIEW: {
    label: 'Open Session in View',
    long: 'Open Session in View',
    tone: 'info',
    icon: 'database',
  },
  HELD_CONNECTION: {
    label: 'Held connection',
    long: 'Connection held without SQL',
    tone: 'warning',
    icon: 'database',
  },
  ROWS_READ_AGAIN: {
    label: 'Same rows again',
    long: 'Same rows read again',
    tone: 'fullscan',
    icon: 'repeat',
  },
  FK_WITHOUT_INDEX: {
    label: 'Foreign key, no index',
    long: 'Foreign key without index',
    tone: 'info',
    icon: 'database',
  },
};

/** Every problem type, in the order the filter lists them. */
export const problemTypeValues = Object.keys(problemTypes) as ProblemType[];

export const problemStatuses: Record<ProblemStatus, { label: string; tone: ChipTone; icon: IconName }> = {
  OPEN: { label: 'Open', tone: 'neutral', icon: 'circle' },
  NOT_DETECTED: { label: 'Not found in the latest analysis', tone: 'neutral', icon: 'circle-minus' },
  WONT_FIX: { label: "Won't fix", tone: 'neutral', icon: 'minus' },
};
