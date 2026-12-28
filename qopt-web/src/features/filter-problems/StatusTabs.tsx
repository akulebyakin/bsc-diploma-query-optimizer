import type { ProblemFilters } from '@/entities/problem';
import { SegmentedControl } from '@/shared/ui';

type Status = ProblemFilters['status'];

interface Props {
  value: Status;
  /** Problems per status with the other filters applied; omitted while the list loads. */
  counts?: Record<Status, number>;
  onChange: (status: Status) => void;
}

const LABELS: Record<Status, string> = {
  OPEN: 'To do',
  IN_PLAN: 'In plan',
  NOT_DETECTED: 'Fixed',
  WONT_FIX: 'Rejected',
  ALL: 'All',
};

/** SCR-05 status filter as one row of segments with counts, so the list needs no status column. Fixed problems have a page. */
export function StatusTabs({ value, counts, onChange }: Props) {
  const options = (['OPEN', 'IN_PLAN', 'WONT_FIX'] as const).map((s) => ({
    value: s,
    label: counts ? `${LABELS[s]} ${counts[s]}` : LABELS[s],
  }));
  return (
    <SegmentedControl
      legend="Status"
      name="problem-status"
      value={value}
      options={options}
      onChange={onChange}
      hideLegend
    />
  );
}
